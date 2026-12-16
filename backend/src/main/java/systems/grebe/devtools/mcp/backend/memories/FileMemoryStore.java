package systems.grebe.devtools.mcp.backend.memories;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import systems.grebe.devtools.mcp.api.MediaTypes;
import systems.grebe.devtools.mcp.backend.blobs.BlobStore;
import systems.grebe.devtools.mcp.backend.skills.SkillService;
import systems.grebe.devtools.mcp.modules.memories.MemoryBackend;
import systems.grebe.devtools.mcp.modules.memories.MemoryViews;
import systems.grebe.devtools.mcp.modules.shares.ShareViews;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Memories als Dateien statt in der Datenbank – für ein eigenes Verzeichnis bzw. Git-Repository, das mehrere Benutzer
 * gemeinsam nutzen können:
 * <pre>
 * root.idx                               Bereiche (Benutzer, global) – Lookup Benutzer → Ordner
 * &lt;md5&gt;/user.idx                        Projekte des Benutzers (Ordner, Anzahl, letzte Änderung)
 * &lt;md5&gt;/&lt;projekt&gt;/project.idx            Memories des Projekts mit allen Metadaten
 * &lt;md5&gt;/&lt;projekt&gt;/&lt;id&gt;.md                nur der Langtext
 * &lt;md5&gt;/&lt;projekt&gt;/&lt;id&gt;/                  angehängte Dateien
 * global/…                               per {@link #share} kopierte Memories, für alle sichtbar
 * .local/…                               temporäre Memories und Rückrufe – nie committet
 * </pre>
 * Alle {@code .idx} sind JSON, Einträge nach Id bzw. Ordner sortiert (lesbare Diffs). {@code project.idx} ist die
 * einzige Quelle der Metadaten; {@code user.idx} und {@code root.idx} sind daraus abgeleitet ({@link #rebuildArea},
 * {@link #rebuildRoot}). Der Ordner eines Benutzers ist der MD5-Hash seines Namens ({@link #userFolder}), damit keine
 * E-Mail-Adressen im Pfad stehen. Ohne Projekt: Ordner {@value #NO_PROJECT}.
 *
 * <p>Sichtbar sind die eigenen, die lokalen und alle globalen Memories; ändern, löschen und teilen darf nur der Autor
 * (fremde globale erscheinen als „geteilt von …“). Suche, Texte und Prüfungen sind dieselben wie in
 * {@link MemoryService}. Mit {@link Sync} (Git) wird nach jeder Änderung festgehalten und vor jeder Suche geholt;
 * Konflikte führen {@link #mergeProjectIndex} und {@link #mergeText} ohne Verlust zusammen. Ids sind Zeitstempel (ms),
 * damit zwei Klone nicht dieselbe vergeben.
 */
public class FileMemoryStore implements MemoryBackend {

    /** Abgleich des Verzeichnisses mit anderen (Git). Die Methoden werfen nicht – der Aufruf läuft lokal weiter. */
    public interface Sync {
        /** Holt Änderungen anderer; {@code true}, wenn sich dadurch etwas geändert hat. */
        boolean pull();

        /** Hält alle Änderungen im Verzeichnis fest; liefert einen Hinweis für das LLM (z.B. Fehler) oder "". */
        String commit(String message);

        /**
         * Verlauf der Dateien zu den Pfadangaben (Git-Pathspecs), neueste Änderung zuerst; {@code null} = kein
         * Verlauf möglich.
         */
        default String history(List<String> pathspecs, int limit) {
            return null;
        }
    }

    public static final Sync NONE = new Sync() {
        @Override
        public boolean pull() {
            return false;
        }

        @Override
        public String commit(String message) {
            return "";
        }
    };

    public static final String ROOT_INDEX = "root.idx";
    public static final String AREA_INDEX = "user.idx";
    public static final String PROJECT_INDEX = "project.idx";
    public static final String TEXT = ".md";
    public static final String GLOBAL = "global";
    /** Temporäre Memories und Rückrufe; Git ignoriert den Ordner. */
    public static final String LOCAL = ".local";
    static final String NO_PROJECT = "_";
    private static final Logger LOG = LoggerFactory.getLogger(FileMemoryStore.class);
    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    /** Eine Memory in {@code project.idx}; {@code origin} = Id des Originals bei einer globalen Kopie. */
    public record Entry(long id, String title, String type, String author, Long origin, String project, String skill,
                        String reference, List<String> tags, String created, String updated) {
    }

    /** {@code project.idx}. */
    public record ProjectIndex(String project, List<Entry> memories) {
    }

    /** Ein Projekt in {@code user.idx}. */
    public record ProjectRef(String project, String folder, int count, String updated) {
    }

    /** {@code user.idx}: {@code area} = Benutzer (E-Mail), {@value #GLOBAL} oder {@value #LOCAL}. */
    public record AreaIndex(String area, List<ProjectRef> projects) {
    }

    /** Ein Bereich in {@code root.idx}; {@code kind} = {@code user} oder {@code global}. */
    public record AreaRef(String area, String folder, String kind) {
    }

    /** {@code root.idx}. */
    public record RootIndex(List<AreaRef> areas) {
    }

    /** Metadaten einer Memory (Inhalt leer, ohne Dateien), Herkunft bei globalen Kopien und Projektordner. */
    private record Located(Memory meta, Long origin, Path group) {
        Path text() {
            return group.resolve(meta.getId() + TEXT);
        }

        Path files() {
            return group.resolve(Long.toString(meta.getId()));
        }

        boolean global() {
            return group.getParent().getFileName().toString().equals(GLOBAL);
        }
    }

    private final Path root;
    private final String user;
    private final Sync sync;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /** @param user Autor neuer Memories, z.B. die E-Mail aus {@code git config user.email} */
    public FileMemoryStore(Path root, String user, Sync sync) {
        this.root = root;
        this.user = user;
        this.sync = sync;
    }

    public Path root() {
        return root;
    }

    @Override
    public void addChangeListener(Runnable listener) {
        listeners.add(listener);
    }

    // ------------------------------------------------------------------ Lesen

    @Override
    public synchronized List<MemoryViews.Entry> overview(String query, String project, String skill, int limit) {
        return find(query, project, skill, null, null, null, Math.max(1, limit)).stream()
                .map(h -> MemoryService.entry(h.memory(), user)).toList();
    }

    @Override
    public synchronized Optional<MemoryViews.Entry> details(long id) {
        return locate(id).map(this::full).map(m -> MemoryService.entry(m, user));
    }

    @Override
    public synchronized int count() {
        return (int) index().stream().filter(l -> l.meta().getOwner().equals(user)).count();
    }

    @Override
    public synchronized Set<String> references() {
        return index().stream().filter(l -> l.meta().getOwner().equals(user)).map(l -> l.meta().getReference())
                .filter(r -> r != null).map(r -> r.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public synchronized List<MemoryViews.Entry> related(List<String> references, String skill, int limit) {
        Set<String> refs = references == null ? Set.of() : references.stream()
                .filter(r -> r != null && !r.isBlank()).map(r -> r.strip().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        String sk = MemoryService.blankToNull(skill) == null ? null : skill.strip().toLowerCase(Locale.ROOT);
        if (refs.isEmpty() && sk == null) {
            return List.of();
        }
        return index().stream().map(Located::meta).filter(m -> m.getOwner().equals(user))
                .filter(m -> (m.getReference() != null && refs.contains(m.getReference().toLowerCase(Locale.ROOT)))
                        || (sk != null && sk.equals(m.getSkill())))
                .limit(Math.max(1, Math.min(MemoryService.MAX_LIMIT, limit)))
                .map(m -> new MemoryViews.Entry(m.getId(), m.getTitle(), null, m.getProject(), m.getSkill(),
                        m.getReference(), m.tagList(), m.getType(), m.getCreatedAt(), m.getUpdatedAt()))
                .toList();
    }

    /** Holt vorher Änderungen anderer ({@link Sync#pull()}). */
    @Override
    public synchronized String search(String query, String project, String skill, String tag, MemoryViews.Type type,
                                      Integer days, Integer limit) {
        if (days != null && days < 1) {
            throw new IllegalArgumentException("'days' muss mindestens 1 sein (leer = beliebig alt).");
        }
        if (sync.pull()) {
            changed();
        }
        return MemoryService.searchResult(find(query, project, skill, tag, type, days, MemoryService.limit(limit)),
                query, project, skill, tag, type, days, user);
    }

    @Override
    public synchronized String view(long id) {
        return MemoryService.render(full(require(id)), user);
    }

    /**
     * Commits zum Text und zu den Dateien der Memory in allen Bereichen und Projektordnern – so bleiben Projektwechsel
     * und gelöschte Memories sichtbar. Holt vorher Änderungen anderer.
     */
    @Override
    public synchronized String history(long id, Integer limit) {
        if (sync.pull()) {
            changed();
        }
        String log = sync.history(List.of(":(glob)*/*/" + id + TEXT, ":(glob)*/*/" + id + "/**"),
                limit == null ? 10 : Math.max(1, Math.min(MemoryService.MAX_LIMIT, limit)));
        if (log == null) {
            throw new IllegalArgumentException(NO_HISTORY);
        }
        return log.isBlank() ? "Kein Verlauf zu Memory #" + id + " – Nummer mit memories_search prüfen (temporäre "
                + "Memories und Rückrufe werden nicht committet)."
                : "Verlauf von Memory #" + id + " (neueste Änderung zuerst):\n" + log.strip();
    }

    // ------------------------------------------------------------------ Schreiben

    @Override
    public synchronized String save(String title, String content, MemoryViews.Type type, String project,
                                    String skill, String reference, List<String> tags, int maxContentChars) {
        String t = MemoryService.requireTitle(title);
        String body = MemoryService.requireContent(content, "content", maxContentChars);
        String p = MemoryService.normalizeProject(project);
        String s = MemoryService.normalizeSkill(skill);
        String r = MemoryService.normalizeReference(reference);
        String tg = SkillService.normalizeTags(tags);
        List<Memory> own = index().stream().map(Located::meta).filter(m -> m.getOwner().equals(user)).toList();
        List<Long> earlier = r == null ? List.of() : own.stream()
                .filter(m -> r.equalsIgnoreCase(m.getReference())).map(Memory::getId).sorted().limit(5).toList();
        Instant now = Instant.now();
        Memory m = Memory.restore(newId(), user, t, body, p, s, r, tg, type, now, now);
        Located at = new Located(m, null, group(m));
        writeText(at, body);
        putIndex(at);
        return MemoryService.saved(m, earlier) + done("Memory #" + m.getId() + " angelegt: " + t);
    }

    @Override
    public synchronized String update(long id, String title, String content, String append, MemoryViews.Type type,
                                      String project, String skill, String reference, List<String> tags,
                                      boolean temporaryOnly, int maxContentChars) {
        Located at = own(id);
        Memory m = full(at);
        String result = MemoryService.apply(m, title, content, append, type, project, skill, reference, tags,
                temporaryOnly, maxContentChars);
        if (result.startsWith("Keine Änderung")) {
            return result;
        }
        Located target = new Located(m, null, group(m));
        if (!target.group().equals(at.group())) { // Projekt oder Lebensdauer geändert: Text und Dateien ziehen um
            move(at.files(), target.files());
            delete(at.text());
            removeIndex(at.group(), id);
        }
        writeText(target, m.getContent());
        putIndex(target);
        return result + done("Memory #" + id + " aktualisiert: " + m.getTitle());
    }

    @Override
    public synchronized String delete(long id, boolean temporaryOnly) {
        Located at = own(id);
        Memory m = full(at);
        if (temporaryOnly) {
            MemoryService.requireTemporary(m, "gelöscht");
        }
        int files = m.getFiles().size();
        remove(at);
        copies(id).forEach(this::remove); // geteilte Kopien gehen mit
        return "Memory #" + id + " („" + m.getTitle() + "“) gelöscht"
                + (files == 0 ? "" : " samt " + files + " Datei(en)") + "."
                + done("Memory #" + id + " gelöscht: " + m.getTitle());
    }

    // ------------------------------------------------------------------ Dateien

    @Override
    public synchronized String attachFile(long id, String filePath, Path source, String mediaType,
                                          boolean temporaryOnly) {
        String p = filePath == null || filePath.isBlank() ? MemoryService.fileName(source)
                : MemoryService.normalizeFilePath(filePath);
        Located at = own(id);
        if (temporaryOnly) {
            MemoryService.requireTemporary(at.meta(), "geändert");
        }
        Path target = at.files().resolve(p);
        boolean existed = Files.exists(target);
        long size;
        try {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            size = Files.size(target);
        } catch (IOException e) {
            throw new UncheckedIOException("Datei " + source + " nicht anhängbar: " + e.getMessage(), e);
        }
        at.meta().touch(Instant.now());
        putIndex(at);
        // shortcut: der Medientyp wird beim Lesen aus dem Namen geraten, ein angegebener geht verloren
        return "Datei '" + p + "' (" + MediaTypes.orGuess(mediaType, p) + ", " + MediaTypes.size(size)
                + ") an Memory #" + id + " " + (existed ? "ersetzt" : "angehängt") + "."
                + done("Datei " + p + " an Memory #" + id);
    }

    @Override
    public synchronized String removeFile(long id, String filePath, boolean temporaryOnly) {
        String p = MemoryService.normalizeFilePath(filePath);
        Located at = own(id);
        Memory m = full(at);
        if (temporaryOnly) {
            MemoryService.requireTemporary(m, "geändert");
        }
        MemoryService.requireFile(m, p);
        delete(at.files().resolve(p));
        at.meta().touch(Instant.now());
        putIndex(at);
        return "Datei '" + p + "' von Memory #" + id + " entfernt." + done("Datei " + p + " von Memory #" + id
                + " entfernt");
    }

    @Override
    public synchronized Optional<MemoryViews.File> file(long id, String filePath) {
        String p = MemoryService.normalizeFilePath(filePath);
        return locate(id).map(this::full).flatMap(m -> m.file(p)).map(MemoryService::view);
    }

    @Override
    public synchronized String viewFile(long id, String filePath) {
        MemoryFile f = MemoryService.requireFile(full(require(id)), MemoryService.normalizeFilePath(filePath));
        String head = "# #" + id + " / " + f.getPath() + " · " + f.getMediaType() + ", " + MediaTypes.size(f.getSize());
        if (!MediaTypes.textual(f.getMediaType()) || f.getSize() > MemoryService.VIEW_MAX) {
            return head + "\n\nNicht als Text anzeigbar – memories_view mit file_path speichert sie als lokale Datei.";
        }
        return head + "\n\n" + f.getText();
    }

    @Override
    public synchronized String exportFile(long id, String filePath, Path target) {
        Located at = require(id);
        MemoryFile f = MemoryService.requireFile(full(at), MemoryService.normalizeFilePath(filePath));
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.copy(at.files().resolve(f.getPath()), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Datei " + target + " nicht schreibbar: " + e.getMessage(), e);
        }
        return "'" + f.getPath() + "' aus Memory #" + id + " gespeichert: " + target + " (" + f.getMediaType() + ", "
                + MediaTypes.size(f.getSize()) + ").";
    }

    // ------------------------------------------------------------------ Teilen

    /**
     * Kopiert eine eigene dauerhafte Memory samt Dateien nach {@value #GLOBAL} – für alle Benutzer des Verzeichnisses
     * sichtbar, schreibgeschützt. Erneut teilen aktualisiert die Kopie, {@code revoke} entfernt sie. Einzelne Benutzer
     * oder Rollen gibt es hier nicht – jedes Ziel heißt „alle“.
     */
    @Override
    public synchronized String share(long id, ShareViews.Request request, boolean revoke) {
        Located at = own(id);
        List<Located> copies = copies(id);
        if (request == null || request.empty()) {
            return copies.isEmpty() ? "Memory #" + id + " ist nicht geteilt."
                    : "Memory #" + id + " ist für alle geteilt (Kopie #" + copies.getFirst().meta().getId() + ").";
        }
        if (revoke) {
            if (copies.isEmpty()) {
                return "Memory #" + id + " war nicht geteilt.";
            }
            copies.forEach(this::remove);
            return "Freigabe von Memory #" + id + " zurückgenommen." + done("Memory #" + id + " nicht mehr geteilt");
        }
        if (at.meta().isEphemeral()) {
            throw new IllegalArgumentException("Memory #" + id + " ist " + at.meta().getType().label() + " und bleibt "
                    + "lokal – teilen lassen sich nur dauerhafte (vorher memories_update mit type=PERMANENT).");
        }
        Memory m = full(at);
        long copyId = copies.isEmpty() ? newId() : copies.getFirst().meta().getId();
        Memory copy = Memory.restore(copyId, user, m.getTitle(), m.getContent(), m.getProject(), m.getSkill(),
                m.getReference(), m.getTags(), m.getType(), m.getCreatedAt(), m.getUpdatedAt());
        Located target = new Located(copy, id, root.resolve(GLOBAL).resolve(projectFolder(m.getProject())));
        copies.stream().filter(c -> !c.group().equals(target.group())).forEach(this::remove);
        deleteTree(target.files());
        copyTree(at.files(), target.files());
        writeText(target, m.getContent());
        putIndex(target);
        return "Memory #" + id + " für alle geteilt: als #" + copyId + " nach „" + GLOBAL + "“ kopiert, für alle "
                + "Benutzer schreibgeschützt. Spätere Änderungen mit memories_share erneut teilen."
                + done("Memory #" + id + " geteilt als #" + copyId + ": " + m.getTitle());
    }

    @Override
    public synchronized List<ShareViews.Share> shares(long id) {
        own(id);
        return copies(id).stream().map(c -> new ShareViews.Share(ShareViews.Target.ALL, ShareViews.EVERYONE,
                c.meta().getUpdatedAt())).toList();
    }

    // ------------------------------------------------------------------ Konflikte (Git)

    /**
     * Zwei Stände einer {@code project.idx} ohne Verlust zusammenführen (wie jj: ein Konflikt hält nichts auf): alle
     * Einträge beider Stände, je Id der neueste ({@code updated}); Einträge ohne Text ({@code exists}) fallen weg – die
     * Memory wurde auf einer Seite gelöscht oder ist umgezogen.
     */
    public static String mergeProjectIndex(String one, String other, LongPredicate exists) {
        ProjectIndex a = JSON.readValue(one, ProjectIndex.class);
        ProjectIndex b = JSON.readValue(other, ProjectIndex.class);
        Map<Long, Entry> merged = new LinkedHashMap<>();
        Stream.concat(entries(a).stream(), entries(b).stream())
                .forEach(e -> merged.merge(e.id(), e, (x, y) -> Instant.parse(y.updated())
                        .isAfter(Instant.parse(x.updated())) ? y : x));
        merged.values().removeIf(e -> !exists.test(e.id()));
        return format(new ProjectIndex(a.project() != null ? a.project() : b.project(), sorted(merged.values())));
    }

    /**
     * Zwei Stände eines Langtexts ohne Verlust zusammenführen: der lokale bleibt; steckt der andere nicht darin, wird
     * er als Konflikt-Abschnitt angehängt.
     */
    public static String mergeText(String remote, String local) {
        if (local.contains(remote.strip())) {
            return local;
        }
        if (remote.contains(local.strip())) {
            return remote;
        }
        return local.stripTrailing() + "\n\n**Konflikt – Stand aus einem anderen Klon:**\n" + remote;
    }

    /** Schreibt {@code user.idx} eines Bereichs aus seinen {@code project.idx} neu (leerer Bereich: entfernt). */
    public static void rebuildArea(Path area) {
        List<ProjectRef> projects = new ArrayList<>();
        for (Path group : subdirs(area)) {
            Path idx = group.resolve(PROJECT_INDEX);
            if (Files.isRegularFile(idx)) {
                ProjectIndex p = readProject(idx);
                List<Entry> list = entries(p);
                projects.add(new ProjectRef(p.project(), group.getFileName().toString(), list.size(),
                        list.stream().map(Entry::updated).max(Comparator.naturalOrder()).orElse(null)));
            }
        }
        Path existing = area.resolve(AREA_INDEX);
        if (projects.isEmpty()) {
            delete(existing);
            deleteIfEmpty(area);
            return;
        }
        String name = Files.isRegularFile(existing) ? read(existing, AreaIndex.class).area()
                : area.getFileName().toString();
        projects.sort(Comparator.comparing(ProjectRef::folder));
        writeAtomic(area, AREA_INDEX, format(new AreaIndex(name, projects)));
    }

    /** Schreibt {@code root.idx} aus den {@code user.idx} der Bereiche neu ({@value #LOCAL} bleibt außen vor). */
    public static void rebuildRoot(Path root) {
        List<AreaRef> areas = new ArrayList<>();
        for (Path area : subdirs(root)) {
            String folder = area.getFileName().toString();
            if (!folder.equals(LOCAL) && Files.isRegularFile(area.resolve(AREA_INDEX))) {
                areas.add(new AreaRef(read(area.resolve(AREA_INDEX), AreaIndex.class).area(), folder,
                        folder.equals(GLOBAL) ? "global" : "user"));
            }
        }
        if (areas.isEmpty()) {
            delete(root.resolve(ROOT_INDEX));
            return;
        }
        areas.sort(Comparator.comparing(AreaRef::folder));
        writeAtomic(root, ROOT_INDEX, format(new RootIndex(areas)));
    }

    // ------------------------------------------------------------------ intern

    private String done(String commitMessage) {
        String note = sync.commit(commitMessage);
        changed();
        return note;
    }

    private void changed() {
        for (Runnable l : listeners) {
            try {
                l.run();
            } catch (RuntimeException e) {
                LOG.warn("Memory-ChangeListener fehlgeschlagen", e);
            }
        }
    }

    private List<MemoryService.Hit> find(String query, String project, String skill, String tag,
                                         MemoryViews.Type type, Integer days, int limit) {
        List<String> terms = MemoryService.terms(query);
        String p = MemoryService.blankToNull(project);
        String s = MemoryService.blankToNull(skill) == null ? null : skill.strip().toLowerCase(Locale.ROOT);
        String t = MemoryService.blankToNull(tag) == null ? null
                : tag.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
        Instant since = days == null ? null : Instant.now().minus(Duration.ofDays(days));
        List<Located> matches = index().stream()
                .filter(l -> p == null || p.equalsIgnoreCase(l.meta().getProject()))
                .filter(l -> s == null || s.equals(l.meta().getSkill()))
                .filter(l -> t == null || l.meta().tagList().contains(t))
                .filter(l -> type == null || l.meta().getType() == type)
                .filter(l -> since == null || !l.meta().getCreatedAt().isBefore(since))
                .toList();
        if (terms.isEmpty()) {
            return matches.stream().limit(limit).map(this::full).map(m -> new MemoryService.Hit(m, 0, null)).toList();
        }
        List<Memory> candidates = matches.stream().map(this::full)
                .filter(m -> terms.stream().anyMatch(term -> contains(m, term)))
                .limit(MemoryService.CANDIDATES).toList();
        return MemoryService.rank(candidates, terms).stream()
                .sorted(Comparator.comparingDouble(MemoryService.Hit::score).reversed()
                        .thenComparing(h -> h.memory().getCreatedAt(), Comparator.reverseOrder()))
                .limit(limit).toList();
    }

    private static boolean contains(Memory m, String term) {
        return Stream.concat(Stream.of(m.getTitle(), m.getContent(), m.getTags(), m.getReference(), m.getProject(),
                        m.getSkill()), m.getFiles().stream().map(MemoryFile::getText))
                .anyMatch(f -> f != null && f.toLowerCase(Locale.ROOT).contains(term));
    }

    private Path userArea() {
        return root.resolve(userFolder(user));
    }

    /** Ordner eines Benutzers: MD5 seines Namens (hex); den Namen nennen {@code user.idx} und {@code root.idx}. */
    public static String userFolder(String user) {
        try {
            byte[] md5 = MessageDigest.getInstance("MD5").digest(user.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md5);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 fehlt", e);
        }
    }

    /** Projektordner einer eigenen Memory: temporäre und Rückrufe lokal, sonst im Bereich des Benutzers. */
    private Path group(Memory m) {
        return (m.isEphemeral() ? root.resolve(LOCAL) : userArea()).resolve(projectFolder(m.getProject()));
    }

    private static String projectFolder(String project) {
        return project == null ? NO_PROJECT : folder(project);
    }

    /** Ordnername: unzulässige Zeichen werden zu {@code _}; reservierte Namen bekommen ein {@code _} davor. */
    private static String folder(String name) {
        String n = name.replaceAll("[^A-Za-z0-9._@-]", "_");
        return n.isEmpty() || n.startsWith(".") || n.equals(GLOBAL) ? "_" + n : n;
    }

    private long newId() {
        long max = scanAll().stream().mapToLong(l -> l.meta().getId()).max().orElse(0);
        return Math.max(System.currentTimeMillis(), max + 1);
    }

    private Located require(long id) {
        return locate(id).orElseThrow(() -> new IllegalArgumentException("Memory #" + id + " gibt es nicht. Mit "
                + "memories_search suchen."));
    }

    /** Eigene Memory – zum Ändern, Löschen und Teilen; fremde globale sind schreibgeschützt. */
    private Located own(long id) {
        Located at = require(id);
        if (!at.meta().getOwner().equals(user)) {
            throw new IllegalArgumentException("Memory #" + id + " ist von " + at.meta().getOwner() + " geteilt und "
                    + "schreibgeschützt – ändern, löschen und teilen kann sie nur der Autor. Eigene Ergänzungen mit "
                    + "memories_save festhalten.");
        }
        return at;
    }

    private Optional<Located> locate(long id) {
        return index().stream().filter(l -> l.meta().getId() == id).findFirst();
    }

    /** Eigene globale Kopien einer Memory. */
    private List<Located> copies(long id) {
        return scan(root.resolve(GLOBAL)).stream()
                .filter(l -> Long.valueOf(id).equals(l.origin()) && l.meta().getOwner().equals(user)).toList();
    }

    /**
     * Sichtbare Memories, neueste zuerst: eigene, lokale und globale – ohne die eigenen globalen Kopien (das Original
     * steht schon da). Doppelte Ids (Umzug gleichzeitig in zwei Klonen) zählen mit dem neuesten Stand.
     */
    private List<Located> index() {
        Map<Long, Located> byId = new LinkedHashMap<>();
        scanAll().stream()
                .filter(l -> !(l.global() && l.origin() != null && l.meta().getOwner().equals(user)))
                .forEach(l -> byId.merge(l.meta().getId(), l,
                        (a, b) -> b.meta().getUpdatedAt().isAfter(a.meta().getUpdatedAt()) ? b : a));
        return byId.values().stream()
                .sorted(Comparator.comparing((Located l) -> l.meta().getCreatedAt())
                        .thenComparing(l -> l.meta().getId()).reversed())
                .toList();
    }

    private List<Located> scanAll() {
        List<Located> all = new ArrayList<>(scan(userArea()));
        all.addAll(scan(root.resolve(GLOBAL)));
        all.addAll(scan(root.resolve(LOCAL)));
        return all;
    }

    /** Memories eines Bereichs über {@code user.idx} (fehlt sie: alle Projektordner) und die {@code project.idx}. */
    private static List<Located> scan(Path area) {
        Path areaIdx = area.resolve(AREA_INDEX);
        List<Path> groups;
        try {
            groups = Files.isRegularFile(areaIdx) ? read(areaIdx, AreaIndex.class).projects().stream()
                    .map(p -> area.resolve(p.folder())).toList() : subdirs(area);
        } catch (RuntimeException e) {
            LOG.warn("{} nicht lesbar, lese die Projektordner: {}", areaIdx, e.getMessage());
            groups = subdirs(area);
        }
        List<Located> all = new ArrayList<>();
        for (Path group : groups) {
            Path idx = group.resolve(PROJECT_INDEX);
            if (!Files.isRegularFile(idx)) {
                continue;
            }
            List<Entry> entries;
            try {
                entries = entries(readProject(idx));
            } catch (RuntimeException e) {
                LOG.warn("{} nicht lesbar, übersprungen: {}", idx, e.getMessage());
                continue;
            }
            for (Entry e : entries) {
                try {
                    all.add(new Located(meta(e), e.origin(), group));
                } catch (RuntimeException ex) {
                    LOG.warn("Eintrag {} in {} nicht lesbar, übersprungen: {}", e.id(), idx, ex.getMessage());
                }
            }
        }
        return all;
    }

    private static Memory meta(Entry e) {
        return Memory.restore(e.id(), e.author(), e.title(), "", e.project(), e.skill(), e.reference(),
                e.tags() == null || e.tags().isEmpty() ? null : String.join(",", e.tags()),
                e.type() == null ? null : MemoryViews.Type.valueOf(e.type()), Instant.parse(e.created()),
                Instant.parse(e.updated()));
    }

    private static Entry entry(Located at) {
        Memory m = at.meta();
        return new Entry(m.getId(), m.getTitle(), m.getType().name(), m.getOwner(), at.origin(), m.getProject(),
                m.getSkill(), m.getReference(), m.tagList(), m.getCreatedAt().toString(),
                m.getUpdatedAt().toString());
    }

    /** Mit Langtext und Dateien; fehlt der Text, bleibt der Inhalt leer. */
    private Memory full(Located at) {
        Memory meta = at.meta();
        String text = "";
        try {
            text = Files.readString(at.text(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warn("Text der Memory #{} nicht lesbar: {}", meta.getId(), e.getMessage());
        }
        Memory m = Memory.restore(meta.getId(), meta.getOwner(), meta.getTitle(), text, meta.getProject(),
                meta.getSkill(), meta.getReference(), meta.getTags(), meta.getType(), meta.getCreatedAt(),
                meta.getUpdatedAt());
        try {
            readFiles(m, at.files());
        } catch (IOException e) {
            LOG.warn("Dateien der Memory #{} nicht lesbar: {}", meta.getId(), e.getMessage());
        }
        return m;
    }

    private static void readFiles(Memory m, Path files) throws IOException {
        if (!Files.isDirectory(files)) {
            return;
        }
        try (Stream<Path> all = Files.walk(files)) {
            for (Path f : all.filter(Files::isRegularFile).sorted().toList()) {
                String path = files.relativize(f).toString().replace('\\', '/');
                String type = MediaTypes.guess(path);
                long size = Files.size(f);
                String text = MediaTypes.textual(type) && size <= MemoryService.VIEW_MAX
                        ? Files.readString(f, StandardCharsets.UTF_8) : "";
                m.addFile(new MemoryFile(m, path, new BlobStore.Blob("", size), type, text,
                        Files.getLastModifiedTime(f).toInstant()));
            }
        }
    }

    private void remove(Located at) {
        delete(at.text());
        deleteTree(at.files());
        removeIndex(at.group(), at.meta().getId());
    }

    private void putIndex(Located at) {
        Map<Long, Entry> entries = readEntries(at.group());
        entries.put(at.meta().getId(), entry(at));
        writeProject(at.group(), at.meta().getProject(), entries.values());
    }

    private void removeIndex(Path group, long id) {
        Map<Long, Entry> entries = readEntries(group);
        Entry removed = entries.remove(id);
        writeProject(group, removed == null ? null : removed.project(), entries.values());
    }

    private static Map<Long, Entry> readEntries(Path group) {
        Path idx = group.resolve(PROJECT_INDEX);
        Map<Long, Entry> byId = new LinkedHashMap<>();
        if (Files.isRegularFile(idx)) {
            entries(readProject(idx)).forEach(e -> byId.put(e.id(), e));
        }
        return byId;
    }

    /** {@code project.idx} schreiben (leer: Ordner entfernen), danach {@code user.idx} und {@code root.idx}. */
    private void writeProject(Path group, String project, Collection<Entry> entries) {
        if (entries.isEmpty()) {
            delete(group.resolve(PROJECT_INDEX));
            deleteIfEmpty(group);
        } else {
            writeAtomic(group, PROJECT_INDEX, format(new ProjectIndex(project, sorted(entries))));
        }
        Path area = group.getParent();
        if (!entries.isEmpty() && !Files.isRegularFile(area.resolve(AREA_INDEX))) {
            // neuer Bereich: Name festhalten (E-Mail statt Hash-Ordner)
            String name = area.equals(userArea()) ? user : area.getFileName().toString();
            writeAtomic(area, AREA_INDEX, format(new AreaIndex(name, List.of())));
        }
        rebuildArea(area);
        rebuildRoot(root);
    }

    private static List<Entry> entries(ProjectIndex p) {
        return p == null || p.memories() == null ? List.of() : p.memories();
    }

    private static List<Entry> sorted(Collection<Entry> entries) {
        return entries.stream().sorted(Comparator.comparingLong(Entry::id)).toList();
    }

    private static ProjectIndex readProject(Path idx) {
        return read(idx, ProjectIndex.class);
    }

    private static <T> T read(Path file, Class<T> type) {
        try {
            return JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), type);
        } catch (IOException e) {
            throw new UncheckedIOException("Index " + file + " nicht lesbar: " + e.getMessage(), e);
        }
    }

    private static String format(Object index) {
        return JSON.writeValueAsString(index) + "\n";
    }

    private static List<Path> subdirs(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isDirectory).filter(d -> !d.getFileName().toString().equals(".git")).sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Verzeichnis " + dir + " nicht lesbar: " + e.getMessage(), e);
        }
    }

    private static void writeText(Located at, String content) {
        writeAtomic(at.group(), at.meta().getId() + TEXT, content);
    }

    /** Über eine temporäre Datei, damit kein halber Stand liegen bleibt. */
    private static void writeAtomic(Path dir, String name, CharSequence text) {
        try {
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, name, ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Nicht speicherbar: " + dir.resolve(name) + ": " + e.getMessage(), e);
        }
    }

    private static void move(Path from, Path to) {
        if (!Files.exists(from)) {
            return;
        }
        try {
            Files.createDirectories(to.getParent());
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Dateien nicht verschiebbar nach " + to + ": " + e.getMessage(), e);
        }
    }

    private static void copyTree(Path from, Path to) {
        if (!Files.isDirectory(from)) {
            return;
        }
        try (Stream<Path> all = Files.walk(from)) {
            for (Path p : all.filter(Files::isRegularFile).toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                Files.createDirectories(target.getParent());
                Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Dateien nicht kopierbar nach " + to + ": " + e.getMessage(), e);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Nicht löschbar: " + file + ": " + e.getMessage(), e);
        }
    }

    private static void deleteIfEmpty(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> rest = Files.list(dir)) {
            if (rest.findAny().isEmpty()) {
                Files.delete(dir);
            }
        } catch (IOException e) {
            LOG.debug("Ordner {} nicht entfernt: {}", dir, e.getMessage());
        }
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Memory-Ordner " + dir + " nicht löschbar: " + e.getMessage(), e);
        }
    }
}
