package systems.grebe.devtools.mcp.modules.memories;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import systems.grebe.devtools.mcp.backend.memories.FileMemoryStore;
import systems.grebe.devtools.mcp.core.CommandRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** Zwei Klone eines Repositorys: was A speichert, findet B bei der Suche – auch bei gleichzeitigem Speichern. */
class GitMemorySyncTest {

    @TempDir
    Path tmp;

    private static final Map<String, String> IDENTITY = Map.of("GIT_AUTHOR_NAME", "Test", "GIT_AUTHOR_EMAIL",
            "test@example.invalid", "GIT_COMMITTER_NAME", "Test", "GIT_COMMITTER_EMAIL", "test@example.invalid");

    @Test
    void saveInOneCloneIsFoundInTheOther() throws Exception {
        Path bare = tmp.resolve("remote.git");
        CommandRunner.run(List.of("git", "init", "--quiet", "--bare", bare.toString()), Duration.ofSeconds(20))
                .orThrow("git init --bare");
        FileMemoryStore a = clone(bare, "a");
        FileMemoryStore b = clone(bare, "b");

        a.save("Erste Memory aus A", "Inhalt alpha", null, null, null, "AI-9", null, 1_000);
        assertThat(b.search("alpha", null, null, null, null, null, null)).contains("Erste Memory aus A");

        // beide speichern, ohne vorher zu holen: Push von A wird abgelehnt, Pull per Rebase (ohne Konflikt), dann Push
        b.save("Aus B", "Inhalt beta", null, null, null, null, null, 1_000);
        a.save("Aus A", "Inhalt gamma", null, null, null, null, null, 1_000);
        assertThat(b.search("gamma", null, null, null, null, null, null)).contains("Aus A");
        assertThat(a.search("beta", null, null, null, null, null, null)).contains("Aus B");
        assertThat(a.count()).isEqualTo(3);
        assertThat(b.count()).isEqualTo(3);
        assertThat(git(tmp.resolve("b"), "status", "--porcelain").output()).isBlank();
        assertThat(git(tmp.resolve("b"), "rev-parse", "--abbrev-ref", "HEAD").output().strip()).isEqualTo("main");
    }

    @Test
    void sameMemoryChangedInBothClonesKeepsBothStates() {
        Path bare = tmp.resolve("remote.git");
        CommandRunner.run(List.of("git", "init", "--quiet", "--bare", bare.toString()), Duration.ofSeconds(20))
                .orThrow("git init --bare");
        FileMemoryStore a = clone(bare, "a");
        FileMemoryStore b = clone(bare, "b");
        String saved = a.save("Gemeinsam", "Basis", null, null, null, null, null, 10_000);
        long id = Long.parseLong(saved.replaceAll("^Memory #(\\d+).*", "$1"));
        b.search("basis", null, null, null, null, null, null);

        // wie jj: der Konflikt hält nichts auf, keiner der beiden Nachträge geht verloren
        a.update(id, null, null, "Nachtrag A", null, null, null, null, null, false, 10_000);
        assertThat(b.update(id, null, null, "Nachtrag B", null, null, null, null, null, false, 10_000))
                .doesNotContain("Hinweis");
        a.search("nachtrag", null, null, null, null, null, null);
        assertThat(a.view(id)).contains("Nachtrag A", "Nachtrag B", "Konflikt");
        assertThat(b.view(id)).isEqualTo(a.view(id));
        assertThat(a.count()).isEqualTo(1);
    }

    @Test
    void usersShareThroughGlobalAndKeepTemporaryLocal() {
        Path bare = tmp.resolve("remote.git");
        CommandRunner.run(List.of("git", "init", "--quiet", "--bare", bare.toString()), Duration.ofSeconds(20))
                .orThrow("git init --bare");
        FileMemoryStore anna = clone(bare, "anna", "anna@example.invalid");
        FileMemoryStore ben = clone(bare, "ben", "ben@example.invalid");

        String saved = anna.save("Release-Ablauf", "Schritte omega", null, "devtools", null, null, null, 1_000);
        long id = Long.parseLong(saved.replaceAll("^Memory #(\\d+).*", "$1"));
        anna.save("Notiz", "temporär omega", systems.grebe.devtools.mcp.modules.memories.MemoryViews.Type.TEMPORARY,
                null, null, null, null, 1_000);
        assertThat(ben.search("omega", null, null, null, null, null, null)).startsWith("Keine Memories");

        anna.share(id, new systems.grebe.devtools.mcp.modules.shares.ShareViews.Request(null, null, true), false);
        assertThat(ben.search("omega", null, null, null, null, null, null))
                .contains("Release-Ablauf", "anna@example.invalid").doesNotContain("Notiz");
        assertThat(git(tmp.resolve("ben"), "ls-files").output())
                .contains("root.idx", FileMemoryStore.userFolder("anna@example.invalid") + "/user.idx",
                        FileMemoryStore.userFolder("anna@example.invalid") + "/devtools/project.idx",
                        "global/user.idx", "global/devtools/project.idx")
                .doesNotContain(".local", "anna@example.invalid/");
        assertThat(git(tmp.resolve("anna"), "status", "--porcelain").output()).isBlank();
    }

    @Test
    void historyFollowsUpdatesProjectMovesAndDeletion() {
        Path bare = tmp.resolve("remote.git");
        CommandRunner.run(List.of("git", "init", "--quiet", "--bare", bare.toString()), Duration.ofSeconds(20))
                .orThrow("git init --bare");
        FileMemoryStore a = clone(bare, "a");
        FileMemoryStore b = clone(bare, "b");
        long id = Long.parseLong(a.save("Verlauf", "Erste Fassung", null, "alt", null, null, null, 10_000)
                .replaceAll("^Memory #(\\d+).*", "$1"));
        a.update(id, null, "Zweite Fassung", null, null, "neu", null, null, null, false, 10_000);
        a.delete(id, false);

        String history = b.history(id, null); // holt vorher
        assertThat(history).contains("gelöscht: Verlauf", "aktualisiert: Verlauf", "angelegt: Verlauf",
                "+Zweite Fassung", "-Erste Fassung", "/alt/" + id + ".md", "/neu/" + id + ".md");
        assertThat(history.indexOf("gelöscht")).isLessThan(history.indexOf("angelegt"));
        assertThat(b.history(id, 1)).contains("gelöscht").doesNotContain("angelegt");
        assertThat(b.history(42, null)).startsWith("Kein Verlauf");
    }

    /** Dieselbe Person auf einem weiteren Rechner. */
    private FileMemoryStore clone(Path bare, String name) {
        return clone(bare, name, IDENTITY.get("GIT_AUTHOR_EMAIL"));
    }

    private FileMemoryStore clone(Path bare, String name, String email) {
        Path dir = tmp.resolve(name);
        GitMemorySync git = GitMemorySync.open(dir, bare.toUri().toString());
        git(dir, "config", "user.name", name);
        git(dir, "config", "user.email", email);
        return new FileMemoryStore(dir, git.user(), git);
    }

    private static CommandRunner.Result git(Path dir, String... args) {
        List<String> cmd = new java.util.ArrayList<>(List.of("git"));
        cmd.addAll(List.of(args));
        return CommandRunner.run(cmd, Duration.ofSeconds(20), StandardCharsets.UTF_8, dir, Map.of());
    }
}
