package systems.grebe.devtools.mcp.backend.memories;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import systems.grebe.devtools.mcp.api.MediaTypes;
import systems.grebe.devtools.mcp.backend.blobs.BlobReferences;
import systems.grebe.devtools.mcp.backend.blobs.BlobStore;
import systems.grebe.devtools.mcp.backend.shares.ItemShare;
import systems.grebe.devtools.mcp.backend.shares.ShareStore;
import systems.grebe.devtools.mcp.backend.skills.SkillOwner;
import systems.grebe.devtools.mcp.backend.skills.SkillService;
import systems.grebe.devtools.mcp.modules.memories.MemoryBackend;
import systems.grebe.devtools.mcp.modules.memories.MemoryViews;
import systems.grebe.devtools.mcp.modules.shares.ShareViews;

/**
 * Fachlogik des Memory-Speichers: Anlegen, Nachtragen, Suchen und Löschen von Memories des aktuellen Benutzers
 * ({@link SkillOwner}). Jede öffentliche Methode läuft in einer Transaktion und liefert kompakten Text für das LLM;
 * fachliche Fehler kommen als {@link IllegalArgumentException} mit einem Hinweis auf den nächsten Schritt.
 *
 * <p><b>Suche:</b> Der Suchtext wird in Begriffe zerlegt; ein Treffer braucht mindestens einen Begriff in Titel,
 * Inhalt, Tags, Bezug, Projekt, Skill oder einer angehängten Textdatei. Gewichtet wird mit {@link Bm25} (Titel und
 * Bezug zählen doppelt); angehängte Textdateien werden dazu in Abschnitte zerlegt, und der beste Abschnitt kommt mit
 * ins Ergebnis. Bei gleichem Gewicht neueste zuerst. Ohne Suchtext liefert die Suche die neuesten Memories.
 *
 * <p><b>Typ:</b> Memories sind dauerhaft, außer sie werden ausdrücklich als temporär angelegt. Mit
 * {@code temporaryOnly} (Aufrufer ohne Freigabe für dauerhafte Memories) lassen sich nur temporäre ändern und
 * löschen; dauerhaft machen lässt sich eine temporäre Memory so nicht.
 *
 * <p><b>Dateien:</b> An eine Memory lassen sich beliebige Dateien hängen (auch binär, ohne Größengrenze); der Inhalt
 * liegt in der {@link BlobStore Dateiablage} im Verzeichnis des Benutzers. Anhängen und Entfernen zählen als Änderung
 * der Memory ({@code temporaryOnly} gilt wie bei {@link #update}).
 *
 * <p><b>Teilen:</b> Eigene Memories lassen sich für andere Benutzer, Rollen oder alle freigeben ({@link ShareStore}).
 * Die Empfänger finden sie in Suche und Übersicht und können sie samt Dateien lesen, aber nicht ändern oder löschen.
 */
@Service
@Transactional
public class MemoryService implements MemoryBackend {

    static final Pattern SKILL = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");
    static final int MAX_TITLE = 200;
    static final int MAX_PROJECT = 100;
    static final int MAX_REFERENCE = 200;
    static final int DEFAULT_LIMIT = 5;
    static final int MAX_LIMIT = 50;
    /** So viele Kandidaten (neueste zuerst) holt die Suche aus der Datenbank, bevor sie gewichtet. */
    static final int CANDIDATES = 500;
    private static final int MAX_TERMS = 10;
    private static final int SNIPPET = 120;
    /** Bis zu dieser Länge liefert memories_search bei genau einem Treffer den Inhalt gleich mit. */
    static final int INLINE_MAX = 4_000;
    /** Angehängte Textdateien bis zu dieser Größe (Bytes) zeigt memories_view direkt. */
    public static final int VIEW_MAX = 200_000;
    static final Pattern FILE_PATH = Pattern.compile("[A-Za-z0-9._/-]+");
    static final int MAX_FILE_PATH = 200;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .withZone(ZoneId.systemDefault());
    private static final Logger LOG = LoggerFactory.getLogger(MemoryService.class);

    private final MemoryRepository memories;
    private final SkillOwner users;
    private final BlobStore blobs;
    private final BlobReferences references;
    private final ShareStore shares;
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

    public MemoryService(MemoryRepository memories, SkillOwner users, BlobStore blobs, BlobReferences references,
                         ShareStore shares) {
        this.memories = memories;
        this.users = users;
        this.blobs = blobs;
        this.references = references;
        this.shares = shares;
    }

    /** Wird nach jeder erfolgreich committeten Änderung aufgerufen – nicht bei Rollback. */
    @Override
    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    // ------------------------------------------------------------------ Oberfläche

    @Override
    @Transactional(readOnly = true)
    public List<MemoryViews.Entry> overview(String query, String project, String skill, int limit) {
        String user = users.email();
        return find(user, query, project, skill, null, null, null, Math.max(1, limit)).stream()
                .map(h -> entry(h.memory(), user)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MemoryViews.Entry> details(long id) {
        String user = users.email();
        return readable(user, id).map(m -> entry(m, user));
    }

    @Override
    @Transactional(readOnly = true)
    public int count() {
        return (int) memories.countByOwner(users.email());
    }

    /**
     * Ob die Memory ohne Freigabe für dauerhafte Memories geändert werden darf (temporär oder Rückruf); unbekannte,
     * fremde oder geteilte Memories wie bei {@link #update}.
     */
    @Transactional(readOnly = true)
    public boolean temporary(long id) {
        return own(users.email(), id).isEphemeral();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> references() {
        return Set.copyOf(memories.referencesOf(users.email()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemoryViews.Entry> related(List<String> references, String skill, int limit) {
        String user = users.email();
        List<String> refs = references == null ? List.of() : references.stream().filter(r -> r != null && !r.isBlank())
                .map(r -> r.strip().toLowerCase(Locale.ROOT)).distinct().toList();
        String sk = blankToNull(skill) == null ? null : skill.strip().toLowerCase(Locale.ROOT);
        if (refs.isEmpty() && sk == null) {
            return List.of();
        }
        Specification<Memory> spec = (root, q, cb) -> {
            List<Predicate> or = new ArrayList<>();
            if (!refs.isEmpty()) {
                or.add(cb.lower(root.<String>get("reference")).in(refs));
            }
            if (sk != null) {
                or.add(cb.equal(root.get("skill"), sk));
            }
            return cb.and(cb.equal(root.get("owner"), user), cb.or(or.toArray(Predicate[]::new)));
        };
        return memories.findAll(spec, PageRequest.of(0, Math.max(1, Math.min(MAX_LIMIT, limit)),
                        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))).stream()
                .map(m -> new MemoryViews.Entry(m.getId(), m.getTitle(), null, m.getProject(), m.getSkill(),
                        m.getReference(), m.tagList(), m.getType(), m.getCreatedAt(), m.getUpdatedAt()))
                .toList();
    }

    static MemoryViews.Entry entry(Memory m, String user) {
        return new MemoryViews.Entry(m.getId(), m.getTitle(), m.getContent(), m.getProject(), m.getSkill(),
                m.getReference(), m.tagList(), m.getType(), m.getCreatedAt(), m.getUpdatedAt(),
                m.getFiles().stream().map(MemoryService::view).toList(),
                m.getOwner().equals(user) ? null : m.getOwner());
    }

    static MemoryViews.File view(MemoryFile f) {
        return new MemoryViews.File(f.getPath(), f.getSize(), f.getMediaType(), f.getBlob(), f.getUpdatedAt());
    }

    // ------------------------------------------------------------------ Lesen

    @Override
    @Transactional(readOnly = true)
    public String search(String query, String project, String skill, String tag, MemoryViews.Type type,
                         Integer days, Integer limit) {
        if (days != null && days < 1) {
            throw new IllegalArgumentException("'days' muss mindestens 1 sein (leer = beliebig alt).");
        }
        String user = users.email();
        return searchResult(find(user, query, project, skill, tag, type, days, limit(limit)), query, project, skill,
                tag, type, days, user);
    }

    static int limit(Integer limit) {
        return limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(MAX_LIMIT, limit));
    }

    /** Ergebnistext von memories_search – auch für {@link FileMemoryStore}. */
    static String searchResult(List<Hit> found, String query, String project, String skill, String tag,
                               MemoryViews.Type type, Integer days, String user) {
        String filters = describeFilters(query, project, skill, tag, type, days);
        if (found.isEmpty()) {
            return filters.isEmpty()
                    ? "Noch keine Memories gespeichert. Nach einer abgeschlossenen Aktion (Ticket reviewt, Fehler "
                    + "behoben, Entscheidung getroffen …) mit memories_save festhalten, was passiert ist."
                    : "Keine Memories gefunden" + filters + ". Mit weniger Begriffen oder ohne Filter erneut suchen.";
        }
        List<String> terms = terms(query);
        if (found.size() == 1 && (!terms.isEmpty() || !filters.isEmpty())
                && found.getFirst().memory().getContent().length() <= INLINE_MAX) {
            Hit hit = found.getFirst();
            return "1 Memory" + filters + " – direkt geladen:\n\n" + render(hit.memory(), user)
                    + (hit.passage() == null ? "" : "\n\nPassender Abschnitt aus " + hit.passage().path() + ":\n"
                    + hit.passage().text());
        }
        StringBuilder sb = new StringBuilder(found.size() + (found.size() == 1 ? " Memory" : " Memories"))
                .append(filters).append(" (").append(terms.isEmpty() ? "neueste" : "beste Treffer")
                .append(" zuerst; laden mit memories_view(id)):\n");
        for (Hit h : found) {
            Memory m = h.memory();
            sb.append(line(m, user)).append("\n  ").append(snippet(m.getContent(), terms)).append('\n');
            if (h.passage() != null) {
                sb.append("  Abschnitt aus ").append(h.passage().path()).append(": ")
                        .append(h.passage().text().replaceAll("\\s+", " ")).append('\n');
            }
        }
        return sb.toString().stripTrailing();
    }

    /** Eine Zeile: Nummer, Datum, Titel und – kompakt – temporär, Projekt, Skill, Bezug, ggf. wer sie geteilt hat. */
    static String line(Memory m, String user) {
        String meta = meta(m, user);
        return "#" + m.getId() + " " + DAY.format(m.getCreatedAt()) + " " + m.getTitle()
                + (meta.isEmpty() ? "" : " [" + meta + "]");
    }

    @Override
    @Transactional(readOnly = true)
    public String view(long id) {
        String user = users.email();
        return render(find(user, id), user);
    }

    /** Kompakter Kopf (eine Zeile Metadaten) plus Inhalt. */
    static String render(Memory m, String user) {
        StringBuilder sb = new StringBuilder("# #").append(m.getId()).append(' ').append(m.getTitle()).append('\n');
        List<String> parts = new ArrayList<>();
        if (!m.getOwner().equals(user)) {
            parts.add("geteilt von " + m.getOwner() + " (schreibgeschützt)");
        }
        if (m.isEphemeral()) {
            parts.add(m.getType().label());
        }
        if (m.getProject() != null) {
            parts.add("Projekt " + m.getProject());
        }
        if (m.getSkill() != null) {
            parts.add("Skill " + m.getSkill());
        }
        if (m.getReference() != null) {
            parts.add("Bezug " + m.getReference());
        }
        if (!m.tagList().isEmpty()) {
            parts.add("Tags " + String.join(", ", m.tagList()));
        }
        parts.add(DATE.format(m.getCreatedAt())
                + (m.getUpdatedAt().equals(m.getCreatedAt()) ? "" : ", geändert " + DATE.format(m.getUpdatedAt())));
        sb.append(String.join(" · ", parts)).append("\n\n").append(m.getContent().strip());
        if (!m.getFiles().isEmpty()) {
            sb.append("\n\nDateien (memories_view mit file_path): ").append(m.getFiles().stream()
                    .map(f -> f.getPath() + " (" + f.getMediaType() + ", " + MediaTypes.size(f.getSize()) + ")")
                    .collect(Collectors.joining(", ")));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ Schreiben

    @Override
    public String save(String title, String content, MemoryViews.Type type, String project, String skill,
                       String reference, List<String> tags, int maxContentChars) {
        String user = users.email();
        String t = requireTitle(title);
        String body = requireContent(content, "content", maxContentChars);
        String p = normalizeProject(project);
        String s = normalizeSkill(skill);
        String r = normalizeReference(reference);
        String tg = SkillService.normalizeTags(tags);
        // vor dem Speichern suchen, damit die neue Memory nicht selbst als Vorgänger erscheint
        List<Long> earlier = r == null ? List.of() : sameReference(user, r);
        Memory m = memories.save(new Memory(user, t, body, p, s, r, tg, type, Instant.now()));
        changed();
        return saved(m, earlier);
    }

    /** @param earlier andere Memories mit demselben Bezug */
    static String saved(Memory m, List<Long> earlier) {
        String r = m.getReference();
        String msg = "Memory #" + m.getId() + (m.isEphemeral() ? " (" + m.getType().label() + ")" : "")
                + " gespeichert.";
        if (!earlier.isEmpty()) {
            msg += " Zu '" + r + "' gibt es außerdem " + earlier.stream().map(id -> "#" + id)
                    .collect(Collectors.joining(", ")) + " – Ergänzungen zu einer bestehenden Aktion besser mit "
                    + "memories_update(id, append=…) nachtragen.";
        }
        return msg;
    }

    @Override
    public String update(long id, String title, String content, String append, MemoryViews.Type type,
                         String project, String skill, String reference, List<String> tags, boolean temporaryOnly,
                         int maxContentChars) {
        Memory m = own(users.email(), id);
        String result = apply(m, title, content, append, type, project, skill, reference, tags, temporaryOnly,
                maxContentChars);
        changed();
        return result;
    }

    /** Ändert die Felder einer eigenen Memory (geprüft wie {@link #update}) und liefert den Ergebnistext. */
    static String apply(Memory m, String title, String content, String append, MemoryViews.Type type,
                        String project, String skill, String reference, List<String> tags, boolean temporaryOnly,
                        int maxContentChars) {
        long id = m.getId();
        if (content != null && append != null) {
            throw new IllegalArgumentException("Entweder 'content' (ersetzt den Inhalt) oder 'append' (hängt einen "
                    + "Nachtrag an) angeben, nicht beides.");
        }
        if (temporaryOnly) {
            requireTemporary(m, "geändert");
            if (type == MemoryViews.Type.PERMANENT) {
                throw new IllegalArgumentException("Memory #" + id + " dauerhaft zu machen braucht die Freigabe für "
                        + "dauerhafte Memories (permissions_request) – ohne sie bleibt sie " + m.getType().label()
                        + ".");
            }
        }
        Instant now = Instant.now();
        List<String> changes = new ArrayList<>();
        if (title != null) {
            m.setTitle(requireTitle(title));
            changes.add("Titel");
        }
        if (content != null) {
            m.setContent(requireContent(content, "content", maxContentChars));
            changes.add("Inhalt");
        }
        if (append != null) {
            String addition = requireContent(append, "append", maxContentChars);
            m.setContent(requireContent(m.getContent() + "\n\n**Nachtrag " + DATE.format(now) + ":**\n" + addition,
                    "content", maxContentChars));
            changes.add("Nachtrag");
        }
        if (project != null) {
            m.setProject(normalizeProject(project));
            changes.add("Projekt");
        }
        if (skill != null) {
            m.setSkill(normalizeSkill(skill));
            changes.add("Skill");
        }
        if (reference != null) {
            m.setReference(normalizeReference(reference));
            changes.add("Bezug");
        }
        if (tags != null) {
            m.setTags(SkillService.normalizeTags(tags));
            changes.add("Tags");
        }
        if (type != null && type != m.getType()) {
            m.setType(type);
            changes.add("jetzt " + type.label());
        }
        if (changes.isEmpty()) {
            return "Keine Änderung an Memory #" + id + " – mindestens ein Feld angeben (z.B. append).";
        }
        m.touch(now);
        return "Memory #" + id + " aktualisiert (" + String.join(", ", changes) + ").";
    }

    @Override
    public String delete(long id, boolean temporaryOnly) {
        Memory m = own(users.email(), id);
        if (temporaryOnly) {
            requireTemporary(m, "gelöscht");
        }
        List<String> attached = m.getFiles().stream().map(MemoryFile::getBlob).toList();
        shares.removeAll(ItemShare.Kind.MEMORY, m.getId());
        memories.delete(m);
        memories.flush();
        references.release(m.getOwner(), attached);
        changed();
        return "Memory #" + id + " („" + m.getTitle() + "“) gelöscht"
                + (attached.isEmpty() ? "" : " samt " + attached.size() + " Datei(en)") + ".";
    }

    // ------------------------------------------------------------------ Dateien

    @Override
    public String attachFile(long id, String filePath, Path source, String mediaType, boolean temporaryOnly) {
        String p = filePath == null || filePath.isBlank() ? fileName(source) : normalizeFilePath(filePath);
        Memory m = own(users.email(), id);
        if (temporaryOnly) {
            requireTemporary(m, "geändert");
        }
        BlobStore.Blob blob;
        try (InputStream in = Files.newInputStream(source)) {
            blob = blobs.put(m.getOwner(), in);
        } catch (IOException e) {
            throw new UncheckedIOException("Datei " + source + " nicht lesbar: " + e.getMessage(), e);
        }
        return attachBlob(id, p, blob.sha(), mediaType, temporaryOnly);
    }

    /**
     * Hängt einen bereits in der Dateiablage des Benutzers liegenden Inhalt (Upload über {@code /blobs}) an bzw.
     * ersetzt die Datei gleichen Pfads.
     */
    public String attachBlob(long id, String filePath, String blob, String mediaType, boolean temporaryOnly) {
        String p = normalizeFilePath(filePath);
        String type = MediaTypes.orGuess(mediaType, p);
        Memory m = own(users.email(), id);
        if (temporaryOnly) {
            requireTemporary(m, "geändert");
        }
        BlobStore.Blob b = blobs.describe(m.getOwner(), BlobStore.requireSha(blob));
        Instant now = Instant.now();
        Optional<MemoryFile> existing = m.file(p);
        String replaced = existing.map(MemoryFile::getBlob).orElse(null);
        String text = extractText(m.getOwner(), b.sha(), type, b.size());
        existing.ifPresentOrElse(f -> f.replace(b, type, text, now),
                () -> m.addFile(new MemoryFile(m, p, b, type, text, now)));
        m.touch(now);
        if (replaced != null && !replaced.equals(b.sha())) {
            memories.flush();
            references.release(m.getOwner(), List.of(replaced));
        }
        changed();
        return "Datei '" + p + "' (" + type + ", " + MediaTypes.size(b.size()) + ") an Memory #" + id + " "
                + (existing.isPresent() ? "ersetzt" : "angehängt") + ".";
    }

    @Override
    public String removeFile(long id, String filePath, boolean temporaryOnly) {
        String p = normalizeFilePath(filePath);
        Memory m = own(users.email(), id);
        if (temporaryOnly) {
            requireTemporary(m, "geändert");
        }
        MemoryFile f = requireFile(m, p);
        m.removeFile(f);
        m.touch(Instant.now());
        memories.flush();
        references.release(m.getOwner(), List.of(f.getBlob()));
        changed();
        return "Datei '" + p + "' von Memory #" + id + " entfernt.";
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MemoryViews.File> file(long id, String filePath) {
        String p = normalizeFilePath(filePath);
        return readable(users.email(), id).flatMap(m -> m.file(p)).map(MemoryService::view);
    }

    @Override
    @Transactional(readOnly = true)
    public String viewFile(long id, String filePath) {
        Memory m = find(users.email(), id);
        MemoryFile f = requireFile(m, normalizeFilePath(filePath));
        String head = "# #" + id + " / " + f.getPath() + " · " + f.getMediaType() + ", " + MediaTypes.size(f.getSize());
        if (!MediaTypes.textual(f.getMediaType()) || f.getSize() > VIEW_MAX) {
            return head + "\n\nNicht als Text anzeigbar – memories_view mit file_path speichert sie als lokale Datei.";
        }
        try {
            return head + "\n\n" + new String(Files.readAllBytes(blobs.require(m.getOwner(), f.getBlob())),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Datei nicht lesbar: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String exportFile(long id, String filePath, Path target) {
        Memory m = find(users.email(), id);
        MemoryFile f = requireFile(m, normalizeFilePath(filePath));
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.copy(blobs.require(m.getOwner(), f.getBlob()), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Datei " + target + " nicht schreibbar: " + e.getMessage(), e);
        }
        return "'" + f.getPath() + "' aus Memory #" + id + " gespeichert: " + target + " (" + f.getMediaType() + ", "
                + MediaTypes.size(f.getSize()) + ").";
    }

    static MemoryFile requireFile(Memory m, String path) {
        return m.file(path).orElseThrow(() -> new IllegalArgumentException("Memory #" + m.getId() + " hat keine Datei '"
                + path + "'. Vorhanden: " + (m.getFiles().isEmpty() ? "keine"
                : m.getFiles().stream().map(MemoryFile::getPath).collect(Collectors.joining(", ")))));
    }

    /** Relativer Pfad ohne {@code ..}, z.B. {@code screenshot.png} oder {@code logs/server.log}. */
    static String normalizeFilePath(String path) {
        String p = path == null ? "" : path.strip().replace('\\', '/');
        boolean valid = !p.isEmpty() && p.length() <= MAX_FILE_PATH && FILE_PATH.matcher(p).matches()
                && Arrays.stream(p.split("/", -1)).noneMatch(x -> x.isEmpty() || x.equals(".")
                || x.equals(".."));
        if (!valid) {
            throw new IllegalArgumentException("Ungültiger Dateipfad '" + path + "': relativ, nur Buchstaben, Ziffern, "
                    + "'.', '_', '-' und '/', ohne '..', max. " + MAX_FILE_PATH + " Zeichen (z.B. 'screenshot.png').");
        }
        return p;
    }

    /** Dateiname der Quelle als Pfad in der Memory; unzulässige Zeichen werden zu {@code _}. */
    static String fileName(Path source) {
        String n = source.getFileName() == null ? "" : source.getFileName().toString();
        n = n.replaceAll("[^A-Za-z0-9._-]", "_");
        if (n.isEmpty() || n.chars().allMatch(c -> c == '.')) {
            n = "datei";
        }
        return n.length() > MAX_FILE_PATH ? n.substring(n.length() - MAX_FILE_PATH) : n;
    }

    // ------------------------------------------------------------------ Suche

    /** Treffer mit BM25-Gewicht und ggf. dem besten Abschnitt einer angehängten Datei. */
    record Hit(Memory memory, double score, Passage passage) {
    }

    /** Abschnitt einer angehängten Textdatei. */
    record Passage(String path, String text) {
    }

    /** Liest angehängte Dateien von vor der Dateisuche einmalig für die Suche ein. */
    @EventListener(ApplicationReadyEvent.class)
    public void indexFiles() {
        List<Object[]> rows = memories.unindexedFiles();
        for (Object[] row : rows) {
            MemoryFile f = (MemoryFile) row[0];
            f.setText(extractText((String) row[1], f.getBlob(), f.getMediaType(), f.getSize()));
        }
        if (!rows.isEmpty()) {
            LOG.info("{} angehängte Datei(en) von Memories für die Suche eingelesen", rows.size());
        }
    }

    /** Text einer angehängten Datei für die Suche; leer bei Binärdateien, zu großen oder unlesbaren Dateien. */
    private String extractText(String owner, String blob, String mediaType, long size) {
        if (!MediaTypes.textual(mediaType) || size > VIEW_MAX) {
            return "";
        }
        try {
            return new String(Files.readAllBytes(blobs.require(owner, blob)), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Angehängte Datei {} nicht für die Suche lesbar: {}", blob, e.getMessage());
            return "";
        }
    }

    private List<Hit> find(String user, String query, String project, String skill, String tag,
                           MemoryViews.Type type, Integer days, int limit) {
        List<String> terms = terms(query);
        String p = blankToNull(project);
        String s = blankToNull(skill);
        String t = blankToNull(tag);
        Instant since = days == null ? null : Instant.now().minus(Duration.ofDays(days));
        List<Long> shared = shares.visible(ItemShare.Kind.MEMORY);
        Specification<Memory> spec = (root, q, cb) -> {
            List<Predicate> and = new ArrayList<>();
            and.add(shared.isEmpty() ? cb.equal(root.get("owner"), user)
                    : cb.or(cb.equal(root.get("owner"), user), root.get("id").in(shared)));
            if (p != null) {
                and.add(cb.equal(cb.lower(root.<String>get("project")), p.toLowerCase(Locale.ROOT)));
            }
            if (s != null) {
                and.add(cb.equal(root.get("skill"), s.toLowerCase(Locale.ROOT)));
            }
            if (t != null) {
                // exakter Tag in der kommagetrennten Liste
                and.add(cb.like(cb.concat(cb.concat(",", root.<String>get("tags")), ","),
                        "%," + t.toLowerCase(Locale.ROOT).replaceAll("\\s+", "-") + ",%"));
            }
            if (type == MemoryViews.Type.PERMANENT) {
                // leer = Memory von vor dem Typ, also dauerhaft
                and.add(cb.or(cb.isNull(root.get("type")), cb.equal(root.get("type"), type.name())));
            } else if (type != null) {
                and.add(cb.equal(root.get("type"), type.name()));
            }
            if (since != null) {
                and.add(cb.greaterThanOrEqualTo(root.get("createdAt"), since));
            }
            if (!terms.isEmpty()) {
                and.add(cb.or(terms.stream().map(term -> anyField(root, q, cb, term)).toArray(Predicate[]::new)));
            }
            return cb.and(and.toArray(Predicate[]::new));
        };
        Sort newest = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        if (terms.isEmpty()) {
            return memories.findAll(spec, PageRequest.of(0, limit, newest)).stream()
                    .map(m -> new Hit(m, 0, null)).toList();
        }
        return rank(memories.findAll(spec, PageRequest.of(0, CANDIDATES, newest)).getContent(), terms).stream()
                .sorted(Comparator.comparingDouble(Hit::score).reversed()
                        .thenComparing(h -> h.memory().getCreatedAt(), Comparator.reverseOrder()))
                .limit(limit).toList();
    }

    /**
     * BM25 über die Memories (Titel und Bezug doppelt) und die Abschnitte ihrer angehängten Textdateien; Gewicht einer
     * Memory = eigenes Gewicht + bester Abschnitt.
     */
    // shortcut: Abschnitte und Wortlisten werden je Suche aus bis zu CANDIDATES Memories neu berechnet; wird die Suche
    // spürbar langsam, die Abschnitte beim Anhängen in einer eigenen Tabelle ablegen.
    static List<Hit> rank(List<Memory> candidates, List<String> terms) {
        List<List<String>> docs = new ArrayList<>();
        List<Integer> memoryOf = new ArrayList<>();
        List<Passage> passages = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            Memory m = candidates.get(i);
            List<String> own = new ArrayList<>();
            for (String field : new String[] {m.getTitle(), m.getTitle(), m.getReference(), m.getReference(),
                    m.getContent(), m.getTags(), m.getProject(), m.getSkill()}) {
                own.addAll(Bm25.tokens(field));
            }
            docs.add(own);
            memoryOf.add(i);
            passages.add(null);
            for (MemoryFile f : m.getFiles()) {
                for (String chunk : Bm25.chunks(f.getText())) {
                    docs.add(Bm25.tokens(chunk));
                    memoryOf.add(i);
                    passages.add(new Passage(f.getPath(), chunk));
                }
            }
        }
        double[] scores = Bm25.scores(docs, terms);
        double[] own = new double[candidates.size()];
        double[] best = new double[candidates.size()];
        Passage[] bestPassage = new Passage[candidates.size()];
        for (int d = 0; d < docs.size(); d++) {
            int i = memoryOf.get(d);
            if (passages.get(d) == null) {
                own[i] = scores[d];
            } else if (scores[d] > best[i]) {
                best[i] = scores[d];
                bestPassage[i] = passages.get(d);
            }
        }
        List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            hits.add(new Hit(candidates.get(i), own[i] + best[i], bestPassage[i]));
        }
        return hits;
    }

    private static Predicate anyField(Root<Memory> root, CriteriaQuery<?> q, CriteriaBuilder cb, String term) {
        String pattern = "%" + term + "%";
        Subquery<Long> inFile = q.subquery(Long.class);
        Root<MemoryFile> f = inFile.from(MemoryFile.class);
        inFile.select(f.get("id")).where(cb.equal(f.get("memory"), root),
                cb.like(cb.lower(f.<String>get("text")), pattern));
        return cb.or(cb.or(List.of("title", "content", "tags", "reference", "project", "skill").stream()
                .map(field -> cb.like(cb.lower(root.<String>get(field)), pattern)).toArray(Predicate[]::new)),
                cb.exists(inFile));
    }

    /** Suchbegriffe: klein, ohne Duplikate, höchstens {@value #MAX_TERMS}. */
    static List<String> terms(String query) {
        String q = blankToNull(query);
        if (q == null) {
            return List.of();
        }
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String part : q.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!part.isEmpty() && set.size() < MAX_TERMS) {
                set.add(part);
            }
        }
        return List.copyOf(set);
    }

    /** Ausschnitt des Inhalts: um den ersten Treffer, sonst der Anfang; Zeilenumbrüche zu Leerzeichen. */
    static String snippet(String content, List<String> terms) {
        String flat = content.strip().replaceAll("\\s+", " ");
        if (flat.length() <= SNIPPET) {
            return flat;
        }
        String lower = flat.toLowerCase(Locale.ROOT);
        int at = terms.stream().mapToInt(lower::indexOf).filter(i -> i >= 0).min().orElse(0);
        int start = Math.max(0, Math.min(at - SNIPPET / 4, flat.length() - SNIPPET));
        int end = Math.min(flat.length(), start + SNIPPET);
        return (start > 0 ? "…" : "") + flat.substring(start, end) + (end < flat.length() ? "…" : "");
    }

    private List<Long> sameReference(String user, String reference) {
        Specification<Memory> spec = (root, q, cb) -> cb.and(cb.equal(root.get("owner"), user),
                cb.equal(cb.lower(root.<String>get("reference")), reference.toLowerCase(Locale.ROOT)));
        return memories.findAll(spec, PageRequest.of(0, 5, Sort.by("id"))).stream().map(Memory::getId).toList();
    }

    private static String meta(Memory m, String user) {
        List<String> parts = new ArrayList<>();
        if (!m.getOwner().equals(user)) {
            parts.add("von " + m.getOwner());
        }
        if (m.isEphemeral()) {
            parts.add(m.getType().label());
        }
        if (m.getProject() != null) {
            parts.add(m.getProject());
        }
        if (m.getSkill() != null) {
            parts.add(m.getSkill());
        }
        if (m.getReference() != null) {
            parts.add(m.getReference());
        }
        return String.join(" · ", parts);
    }

    private static String describeFilters(String query, String project, String skill, String tag,
                                          MemoryViews.Type type, Integer days) {
        StringBuilder sb = new StringBuilder();
        if (blankToNull(query) != null) {
            sb.append(" für '").append(query.strip()).append('\'');
        }
        if (blankToNull(project) != null) {
            sb.append(" in Projekt '").append(project.strip()).append('\'');
        }
        if (blankToNull(skill) != null) {
            sb.append(" zu Skill '").append(skill.strip()).append('\'');
        }
        if (blankToNull(tag) != null) {
            sb.append(" mit Tag '").append(tag.strip()).append('\'');
        }
        if (type != null) {
            sb.append(switch (type) {
                case PERMANENT -> " (nur dauerhafte)";
                case TEMPORARY -> " (nur temporäre)";
                case INVOCATION -> " (nur Rückrufe)";
            });
        }
        if (days != null) {
            sb.append(" der letzten ").append(days).append(days == 1 ? " Tag" : " Tage");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ intern

    /** Eigene oder für den Benutzer freigegebene Memory – zum Lesen. */
    private Optional<Memory> readable(String user, long id) {
        return memories.findByIdAndOwner(id, user).or(() -> shares.visible(ItemShare.Kind.MEMORY).contains(id)
                ? memories.findById(id) : Optional.empty());
    }

    private Memory find(String user, long id) {
        return readable(user, id).orElseThrow(() -> notFound(id));
    }

    /** Eigene Memory – zum Ändern, Löschen und Teilen; eine geteilte ist schreibgeschützt. */
    private Memory own(String user, long id) {
        return memories.findByIdAndOwner(id, user).orElseThrow(() -> readable(user, id)
                .map(m -> new IllegalArgumentException("Memory #" + id + " ist von " + m.getOwner() + " geteilt und "
                        + "schreibgeschützt – ändern, löschen und teilen kann sie nur der Eigentümer. Eigene Ergänzungen "
                        + "mit memories_save festhalten."))
                .orElseGet(() -> notFound(id)));
    }

    private static IllegalArgumentException notFound(long id) {
        return new IllegalArgumentException("Memory #" + id + " gibt es nicht (oder sie gehört einem anderen "
                + "Benutzer). Mit memories_search suchen.");
    }

    // ------------------------------------------------------------------ Teilen

    /**
     * Gibt eine eigene Memory frei bzw. nimmt Freigaben zurück ({@code revoke}); ohne Ziele nur der aktuelle Stand.
     * Rückrufe ({@link MemoryViews.Type#INVOCATION}) lassen sich nicht teilen.
     */
    @Override
    public String share(long id, ShareViews.Request request, boolean revoke) {
        Memory m = own(users.email(), id);
        boolean change = request != null && !request.empty();
        if (change && !revoke && m.getType() == MemoryViews.Type.INVOCATION) {
            throw new IllegalArgumentException("Memory #" + id + " ist ein Rückruf und wird nach der Zustellung "
                    + "gelöscht – teilen lassen sich dauerhafte und temporäre Memories.");
        }
        String result = shares.apply(ItemShare.Kind.MEMORY, m.getId(), "Memory #" + id, request, revoke);
        if (change) {
            changed();
        }
        return result;
    }

    /** Freigaben einer eigenen Memory. */
    @Override
    @Transactional(readOnly = true)
    public List<ShareViews.Share> shares(long id) {
        return shares.of(ItemShare.Kind.MEMORY, own(users.email(), id).getId());
    }

    /** Ohne Freigabe für dauerhafte Memories: nur temporäre und Rückrufe dürfen geändert bzw. gelöscht werden. */
    static void requireTemporary(Memory m, String action) {
        if (!m.isEphemeral()) {
            throw new IllegalArgumentException("Memory #" + m.getId() + " ist dauerhaft und darf hier nicht "
                    + action + " werden – ohne Freigabe nur temporäre Memories und Rückrufe. Freigabe für dauerhafte "
                    + "Memories mit permissions_request anfragen oder den Nutzer fragen.");
        }
    }

    private void changed() {
        if (changeListeners.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    fireChanged();
                }
            });
        } else {
            fireChanged();
        }
    }

    private void fireChanged() {
        for (Runnable l : changeListeners) {
            try {
                l.run();
            } catch (RuntimeException e) {
                LOG.warn("Memory-ChangeListener fehlgeschlagen", e);
            }
        }
    }

    static String requireTitle(String title) {
        String t = title == null ? "" : title.strip().replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            throw new IllegalArgumentException("'title' fehlt: eine Zeile, was getan wurde, z.B. 'Ticket ABC-123 "
                    + "reviewt: Akzeptanzkriterien fehlen'.");
        }
        if (t.length() > MAX_TITLE) {
            throw new IllegalArgumentException("'title' ist " + t.length() + " Zeichen lang (max. " + MAX_TITLE
                    + "). Details gehören in 'content'.");
        }
        return t;
    }

    static String requireContent(String content, String field, int maxContentChars) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("'" + field + "' darf nicht leer sein.");
        }
        if (content.length() > maxContentChars) {
            throw new IllegalArgumentException("'" + field + "' ist " + content.length() + " Zeichen lang (max. "
                    + maxContentChars + "). Auf Ergebnis, Entscheidungen und Begründung kürzen.");
        }
        return content;
    }

    static String normalizeProject(String project) {
        String p = blankToNull(project);
        if (p != null && p.length() > MAX_PROJECT) {
            throw new IllegalArgumentException("'project' ist zu lang (max. " + MAX_PROJECT + " Zeichen) – den "
                    + "Namen aus projects_list verwenden.");
        }
        return p;
    }

    static String normalizeSkill(String skill) {
        String s = blankToNull(skill);
        if (s == null) {
            return null;
        }
        s = s.toLowerCase(Locale.ROOT);
        if (!SKILL.matcher(s).matches()) {
            throw new IllegalArgumentException("Ungültiger Skill-Name '" + skill + "': den Namen aus skills_list "
                    + "verwenden (z.B. 'ticket-review').");
        }
        return s;
    }

    static String normalizeReference(String reference) {
        String r = blankToNull(reference);
        if (r != null && r.length() > MAX_REFERENCE) {
            throw new IllegalArgumentException("'reference' ist zu lang (max. " + MAX_REFERENCE + " Zeichen).");
        }
        return r;
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
