package systems.grebe.devtools.mcp.modules.memories;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BinaryOperator;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import systems.grebe.devtools.mcp.backend.memories.FileMemoryStore;
import systems.grebe.devtools.mcp.core.CommandRunner;

/**
 * Git als Memory-Speicher: Nach jeder Änderung wird alles direkt auf {@value #BRANCH} committet und – wenn es einen
 * Remote gibt – gepusht; vor jeder Suche wird kurz geholt und, wenn nötig, per Rebase gezogen. Fehler (offline, keine
 * Rechte …) brechen den Aufruf nicht ab: die Memory bleibt lokal, das LLM bekommt einen Hinweis.
 *
 * <p>Konflikte halten wie bei jj nichts auf und verlieren nichts ({@link #resolve}): Da jede Memory ihren eigenen
 * Ordner hat, entstehen sie nur, wenn zwei Klone dieselbe Memory ändern.
 */
final class GitMemorySync implements FileMemoryStore.Sync {

    static final String BRANCH = "main";
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_HISTORY = 30_000;
    private static final Duration CLONE_TIMEOUT = Duration.ofMinutes(2);
    /** Nie nach Zugangsdaten fragen – sonst hängt der MCP-Aufruf bis zum Timeout. */
    private static final Map<String, String> ENV = Map.of("GIT_TERMINAL_PROMPT", "0");
    private static final Logger LOG = LoggerFactory.getLogger(GitMemorySync.class);

    private final Path dir;

    private GitMemorySync(Path dir) {
        this.dir = dir;
    }

    /**
     * Öffnet das Repository in {@code dir}; liegt dort noch keins, wird {@code url} geklont bzw. ohne URL ein neues
     * angelegt.
     */
    static GitMemorySync open(Path dir, String url) {
        GitMemorySync git = new GitMemorySync(dir);
        if (!Files.isDirectory(dir.resolve(".git"))) {
            git.create(url);
        }
        git.excludeLocal();
        return git;
    }

    /** Autor neuer Memories: {@code git config user.email}, sonst der Benutzername des Systems. */
    String user() {
        String email = git(TIMEOUT, "config", "user.email").output().strip();
        return email.isEmpty() || email.contains("\n") ? System.getProperty("user.name") : email;
    }

    /** Temporäre Memories und Rückrufe nie committen – je Klon in {@code .git/info/exclude}, ohne Commit. */
    private void excludeLocal() {
        Path file = dir.resolve(".git/info/exclude");
        String rule = "/" + FileMemoryStore.LOCAL + "/";
        try {
            String current = Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
            if (current.lines().noneMatch(rule::equals)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, current + (current.isEmpty() || current.endsWith("\n") ? "" : "\n") + rule
                        + "\n", StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(file + " nicht schreibbar: " + e.getMessage(), e);
        }
    }

    private void create(String url) {
        try {
            if (url == null || url.isBlank()) {
                Files.createDirectories(dir);
                git(TIMEOUT, "init", "--quiet").orThrow("git init in " + dir);
            } else {
                if (Files.isDirectory(dir) && !empty(dir)) {
                    throw new IllegalArgumentException("Memory-Verzeichnis " + dir + " ist nicht leer und kein "
                            + "Git-Repository – leeres Verzeichnis wählen oder das Repository selbst dorthin klonen.");
                }
                Files.createDirectories(dir);
                CommandRunner.run(List.of("git", "clone", "--quiet", url.strip(), dir.toString()), CLONE_TIMEOUT,
                        StandardCharsets.UTF_8, dir.getParent(), ENV).orThrow("git clone " + url);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Memory-Verzeichnis " + dir + " nicht anlegbar: " + e.getMessage(), e);
        }
        if (!git(TIMEOUT, "rev-parse", "--verify", "--quiet", "HEAD").ok()) {
            git(TIMEOUT, "symbolic-ref", "HEAD", "refs/heads/" + BRANCH); // leeres Repository: gleich auf main
        }
    }

    @Override
    public boolean pull() {
        try {
            if (!hasRemote()) {
                return false;
            }
            CommandRunner.Result fetch = git(TIMEOUT, "fetch", "--quiet", "origin");
            if (!fetch.ok()) {
                LOG.warn("Memories: git fetch fehlgeschlagen: {}", firstLine(fetch));
                return false;
            }
            String remote = "refs/remotes/origin/" + BRANCH;
            if (!git(TIMEOUT, "rev-parse", "--verify", "--quiet", remote).ok()
                    || "0".equals(git(TIMEOUT, "rev-list", "--count", "HEAD.." + remote).output().strip())) {
                return false; // Remote leer oder nichts Neues
            }
            CommandRunner.Result pull = git(TIMEOUT, "pull", "--rebase", "--autostash", "--quiet", "origin", BRANCH);
            if (!pull.ok() && !resolveConflicts()) {
                git(TIMEOUT, "rebase", "--abort");
                LOG.warn("Memories: git pull fehlgeschlagen: {}", firstLine(pull));
                return false;
            }
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Memories: Abgleich mit Git fehlgeschlagen", e);
            return false;
        }
    }

    /** Löst die Konflikte des laufenden Rebase Schritt für Schritt auf; {@code false}, wenn es kein Konflikt war. */
    private boolean resolveConflicts() {
        for (int step = 0; step < 1_000 && rebasing(); step++) {
            List<String> conflicted = git(TIMEOUT, "diff", "--name-only", "--diff-filter=U").output().lines()
                    .filter(l -> !l.isBlank()).toList();
            if (conflicted.isEmpty()) {
                return false;
            }
            // erst Texte und Dateien, dann project.idx (braucht die Texte), dann user.idx und root.idx (abgeleitet)
            conflicted.stream().sorted(Comparator.comparingInt(GitMemorySync::order)).forEach(this::resolve);
            git(TIMEOUT, "add", "-A").orThrow("git add");
            git(TIMEOUT, "-c", "core.editor=true", "rebase", "--continue");
        }
        return !rebasing();
    }

    private boolean rebasing() {
        return Files.isDirectory(dir.resolve(".git/rebase-merge")) || Files.isDirectory(dir.resolve(".git/rebase-apply"));
    }

    private static int order(String path) {
        return path.equals(FileMemoryStore.ROOT_INDEX) ? 3 : path.endsWith("/" + FileMemoryStore.AREA_INDEX) ? 2
                : path.endsWith("/" + FileMemoryStore.PROJECT_INDEX) ? 1 : 0;
    }

    /**
     * Ein Konflikt, ohne dass ein Stand verloren geht. Beim Rebase ist Stufe 2 („ours“) der Remote-Stand, Stufe 3
     * („theirs“) der lokale Commit.
     * <ul>
     * <li>{@code <bereich>/<projekt>/<id>.md}: {@link FileMemoryStore#mergeText} – der lokale Text bleibt,
     * abweichender Remote-Text wird als Konflikt-Abschnitt angehängt;</li>
     * <li>{@code project.idx}: {@link FileMemoryStore#mergeProjectIndex} – alle Einträge beider Stände, je Id der
     * neueste, ohne die gelöschter Memories;</li>
     * <li>{@code user.idx}, {@code root.idx}: aus den Ordnern neu geschrieben;</li>
     * <li>angehängte Dateien: der Remote-Stand bleibt, der lokale kommt als {@code konflikt-<name>} daneben;</li>
     * <li>gelöscht gegen geändert: der vorhandene Stand bleibt.</li>
     * </ul>
     */
    private void resolve(String path) {
        Path file = dir.resolve(path);
        try {
            if (path.matches("[^/]+/[^/]+/\\d+\\" + FileMemoryStore.TEXT)) {
                Files.writeString(file, merged(path, FileMemoryStore::mergeText), StandardCharsets.UTF_8);
            } else if (path.matches("[^/]+/[^/]+/" + FileMemoryStore.PROJECT_INDEX)) {
                Path group = file.getParent();
                Files.writeString(file, merged(path, (remote, local) -> FileMemoryStore.mergeProjectIndex(remote,
                        local, id -> Files.exists(group.resolve(id + FileMemoryStore.TEXT)))), StandardCharsets.UTF_8);
            } else if (order(path) >= 2) {
                // gültigen Stand holen (für den Namen des Bereichs), dann aus den Ordnern neu schreiben
                if (!git(TIMEOUT, "checkout", "--ours", "--", path).ok()) {
                    git(TIMEOUT, "checkout", "--theirs", "--", path);
                }
                if (order(path) == 2) {
                    FileMemoryStore.rebuildArea(file.getParent());
                } else {
                    FileMemoryStore.rebuildRoot(dir);
                }
            } else if (git(TIMEOUT, "checkout", "--theirs", "--", path).ok()) {
                Path local = file.resolveSibling("konflikt-" + file.getFileName());
                if (git(TIMEOUT, "show", ":2:" + path).ok()) { // auch remote vorhanden: beide behalten
                    Files.move(file, local, StandardCopyOption.REPLACE_EXISTING);
                    git(TIMEOUT, "checkout", "--ours", "--", path);
                }
            } else {
                git(TIMEOUT, "checkout", "--ours", "--", path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Konflikt in " + path + " nicht lösbar: " + e.getMessage(), e);
        }
    }

    /** Beide Stände einer Textdatei zusammengeführt; fehlt einer (gelöscht), bleibt der andere. */
    private String merged(String path, BinaryOperator<String> merge) {
        CommandRunner.Result remote = git(TIMEOUT, "show", ":2:" + path);
        CommandRunner.Result local = git(TIMEOUT, "show", ":3:" + path);
        return !remote.ok() ? local.output() : !local.ok() ? remote.output() : merge.apply(remote.output(),
                local.output());
    }

    /** Je Commit Datum, Kurz-Hash und Meldung, darunter der Diff; sehr lange Verläufe werden gekürzt. */
    @Override
    public String history(List<String> pathspecs, int limit) {
        if (!git(TIMEOUT, "rev-parse", "--verify", "--quiet", "HEAD").ok()) {
            return ""; // noch kein Commit
        }
        List<String> cmd = new ArrayList<>(List.of("log", "-n", Integer.toString(limit), "--no-color",
                "--date=format:%Y-%m-%d %H:%M", "--format=%n## %ad · %h · %s", "-p", "--"));
        cmd.addAll(pathspecs);
        CommandRunner.Result log = git(TIMEOUT, cmd.toArray(String[]::new));
        if (!log.ok()) {
            throw new IllegalArgumentException("git log fehlgeschlagen: " + firstLine(log));
        }
        String out = log.output();
        return out.length() <= MAX_HISTORY ? out : out.substring(0, MAX_HISTORY)
                + "\n… gekürzt – mit kleinerem limit weniger Änderungen abrufen.";
    }

    @Override
    public String commit(String message) {
        try {
            git(TIMEOUT, "add", "-A").orThrow("git add");
            if (git(TIMEOUT, "diff", "--cached", "--quiet").ok()) {
                return ""; // nichts zu committen
            }
            CommandRunner.Result commit = git(TIMEOUT, "commit", "--quiet", "-m", message);
            if (!commit.ok()) {
                return " Hinweis: Git-Commit fehlgeschlagen, die Änderung liegt nur im Verzeichnis (" + firstLine(commit)
                        + ").";
            }
            return hasRemote() ? push() : "";
        } catch (RuntimeException e) {
            return " Hinweis: Git fehlgeschlagen, die Änderung liegt nur im Verzeichnis (" + e.getMessage() + ").";
        }
    }

    /** Push auf main; abgelehnt (jemand war schneller) → einmal holen und erneut. */
    private String push() {
        CommandRunner.Result push = git(TIMEOUT, "push", "--quiet", "origin", "HEAD:" + BRANCH);
        if (!push.ok()) {
            pull();
            push = git(TIMEOUT, "push", "--quiet", "origin", "HEAD:" + BRANCH);
        }
        return push.ok() ? "" : " Hinweis: Git-Push fehlgeschlagen, lokal committet – wird beim nächsten Speichern "
                + "erneut versucht (" + firstLine(push) + ").";
    }

    private boolean hasRemote() {
        return git(TIMEOUT, "remote").output().lines().anyMatch("origin"::equals);
    }

    private CommandRunner.Result git(Duration timeout, String... args) {
        List<String> cmd = new ArrayList<>(List.of("git"));
        cmd.addAll(List.of(args));
        return CommandRunner.run(cmd, timeout, StandardCharsets.UTF_8, dir, ENV);
    }

    private static String firstLine(CommandRunner.Result r) {
        return r.timedOut() ? "Zeitüberschreitung" : r.output().strip().lines().findFirst().orElse("Exit " + r.exitCode());
    }

    private static boolean empty(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.findAny().isEmpty();
        }
    }
}
