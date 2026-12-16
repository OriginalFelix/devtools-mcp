package systems.grebe.devtools.mcp.backend.memories;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import systems.grebe.devtools.mcp.modules.memories.MemoryViews;
import systems.grebe.devtools.mcp.modules.shares.ShareViews;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Memories als Dateien: Struktur Benutzer/Projekt, JSON-Indizes, Teilen über global, lokale temporäre Memories. */
class FileMemoryStoreTest {

    private static final String ANNA = "anna@example.invalid";
    private static final String BEN = "ben@example.invalid";
    private static final ShareViews.Request ALL = new ShareViews.Request(null, null, true);

    @TempDir
    Path dir;

    private final List<String> commits = new ArrayList<>();
    private int pulls;

    private FileMemoryStore store(String user) {
        return new FileMemoryStore(dir, user, new FileMemoryStore.Sync() {
            @Override
            public boolean pull() {
                pulls++;
                return false;
            }

            @Override
            public String commit(String message) {
                commits.add(message);
                return "";
            }
        });
    }

    private static long id(String saved) {
        return Long.parseLong(saved.replaceAll("^Memory #(\\d+).*", "$1"));
    }

    @Test
    void roundTripInUserAndProjectFolders() throws Exception {
        FileMemoryStore store = store(ANNA);
        long id = id(store.save("Ticket ABC-1 reviewt: Kriterien fehlen", "Zeile 1\n---\nZeile: 2", null, "proj",
                "ticket-review", "ABC-1", List.of("Review"), 10_000));
        assertThat(commits).containsExactly("Added Memory (" + id + ")");
        assertThat(Files.readString(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/proj/project.idx")))
                .contains("\"ABC-1\"", "\"review\"", "Kriterien fehlen", ANNA).doesNotContain("Zeile 1");
        assertThat(Files.readString(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/proj/" + id + ".md"))).isEqualTo("Zeile 1\n---\nZeile: 2");
        assertThat(Files.readString(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/user.idx"))).contains("\"proj\"", ANNA);
        assertThat(Files.readString(dir.resolve("root.idx"))).contains(ANNA, "\"user\"");

        FileMemoryStore fresh = store(ANNA);
        assertThat(fresh.count()).isEqualTo(1);
        assertThat(fresh.references()).containsExactly("abc-1");
        assertThat(fresh.related(List.of("abc-1"), null, 5)).extracting(MemoryViews.Entry::id).containsExactly(id);
        assertThat(fresh.search("kriterien", null, null, null, null, null, null))
                .contains("direkt geladen", "Zeile 1\n---\nZeile: 2");
        assertThat(pulls).isEqualTo(1);
        assertThat(fresh.search(null, null, null, "review", MemoryViews.Type.PERMANENT, 1, null)).contains("#" + id);

        assertThat(fresh.update(id, null, null, "erledigt", null, null, null, null, null, false, 10_000))
                .contains("Nachtrag");
        assertThat(fresh.view(id)).contains("**Nachtrag", "erledigt");
        assertThatThrownBy(() -> fresh.update(id, "x", null, null, null, null, null, null, null, true, 10_000))
                .hasMessageContaining("dauerhaft");

        Path log = Files.writeString(dir.resolveSibling(dir.getFileName() + "-server.log"), "Fehler XYZ-42 im Log");
        assertThat(fresh.attachFile(id, "logs/server.log", log, null, false)).contains("angehängt");
        assertThat(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/proj/" + id + "/logs/server.log")).exists();
        assertThat(fresh.search("xyz-42", null, null, null, null, null, null)).contains("server.log");

        // Projekt geändert: Text, Dateien und Eintrag ziehen um, leere Ordner verschwinden
        assertThat(fresh.update(id, null, null, null, null, "anderes/projekt", null, null, null, false, 10_000))
                .contains("Projekt");
        assertThat(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/proj")).doesNotExist();
        assertThat(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/anderes_projekt/" + id + ".md")).exists();
        assertThat(Files.readString(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/user.idx"))).contains("anderes_projekt")
                .doesNotContain("\"proj\"");
        assertThat(fresh.viewFile(id, "logs/server.log")).contains("Fehler XYZ-42");
        assertThat(fresh.removeFile(id, "logs/server.log", false)).contains("entfernt");

        assertThatThrownBy(() -> new FileMemoryStore(dir, ANNA, FileMemoryStore.NONE).history(id, null))
                .hasMessageContaining("nur mit dem Memory-Speicher „git“");
        assertThat(fresh.delete(id, false)).contains("gelöscht");
        assertThat(fresh.count()).isZero();
        assertThat(dir.resolve(FileMemoryStore.userFolder(ANNA))).doesNotExist();
        assertThat(dir.resolve("root.idx")).doesNotExist();
    }

    @Test
    void temporaryMemoriesStayLocalUntilPermanent() {
        FileMemoryStore store = store(ANNA);
        long id = id(store.save("Zwischenstand", "läuft", MemoryViews.Type.TEMPORARY, null, null, null, null, 1_000));
        assertThat(dir.resolve(".local/_/" + id + ".md")).exists();
        assertThat(dir.resolve(FileMemoryStore.userFolder(ANNA))).doesNotExist();
        assertThatThrownBy(() -> store.share(id, ALL, false)).hasMessageContaining("bleibt lokal");

        store.update(id, null, null, null, MemoryViews.Type.PERMANENT, null, null, null, null, false, 1_000);
        assertThat(dir.resolve(".local/_")).doesNotExist();
        assertThat(dir.resolve(FileMemoryStore.userFolder(ANNA) + "/_/" + id + ".md")).exists();
        assertThat(store.count()).isEqualTo(1);
    }

    @Test
    void shareCopiesToGlobalReadOnlyForOthers() throws Exception {
        FileMemoryStore anna = store(ANNA);
        FileMemoryStore ben = store(BEN);
        long id = id(anna.save("Deployment-Ablauf", "Schritt 1", null, "devtools", null, "AI-9", null, 1_000));
        ben.save("Bens eigene", "privat", null, null, null, null, null, 1_000);

        // private Memories anderer bleiben unsichtbar
        assertThat(ben.search("schritt", null, null, null, null, null, null)).startsWith("Keine Memories");
        assertThat(anna.search("privat", null, null, null, null, null, null)).startsWith("Keine Memories");

        String shared = anna.share(id, ALL, false);
        long copy = Long.parseLong(shared.replaceAll("(?s).*als #(\\d+).*", "$1"));
        assertThat(dir.resolve("global/devtools/" + copy + ".md")).exists();
        assertThat(Files.readString(dir.resolve("global/devtools/project.idx"))).contains(Long.toString(id));
        assertThat(Files.readString(dir.resolve("root.idx"))).contains("\"global\"", ANNA, BEN);
        assertThat(anna.count()).isEqualTo(1); // eigene Kopie erscheint nicht doppelt
        assertThat(anna.shares(id)).extracting(ShareViews.Share::target).containsExactly(ShareViews.Target.ALL);

        assertThat(ben.search("schritt", null, null, null, null, null, null)).contains("Deployment-Ablauf", ANNA);
        assertThat(ben.view(copy)).contains("geteilt von " + ANNA);
        assertThatThrownBy(() -> ben.update(copy, "x", null, null, null, null, null, null, null, false, 1_000))
                .hasMessageContaining("schreibgeschützt");

        // erneut teilen aktualisiert dieselbe Kopie
        anna.update(id, null, null, "Schritt 2", null, null, null, null, null, false, 1_000);
        assertThat(anna.share(id, ALL, false)).contains("als #" + copy);
        assertThat(ben.view(copy)).contains("Schritt 2");

        assertThat(anna.share(id, ALL, true)).contains("zurückgenommen");
        assertThat(dir.resolve("global")).doesNotExist();
        anna.share(id, ALL, false);
        anna.delete(id, false);
        assertThat(dir.resolve("global")).doesNotExist(); // Kopie geht mit dem Original
    }

    @Test
    void mergeKeepsEverything() {
        String remote = """
                {"project": "p", "memories": [
                  {"id": 1, "title": "Alt", "type": "PERMANENT", "author": "a", "created": "2026-01-01T00:00:00Z",
                   "updated": "2026-01-01T00:00:00Z"},
                  {"id": 2, "title": "Remote", "type": "PERMANENT", "author": "a", "created": "2026-01-02T00:00:00Z",
                   "updated": "2026-01-02T00:00:00Z"}]}""";
        String local = """
                {"project": "p", "memories": [
                  {"id": 1, "title": "Neu", "type": "PERMANENT", "author": "a", "created": "2026-01-01T00:00:00Z",
                   "updated": "2026-01-05T00:00:00Z"},
                  {"id": 3, "title": "Gelöscht", "type": "PERMANENT", "author": "a", "created": "2026-01-03T00:00:00Z",
                   "updated": "2026-01-03T00:00:00Z"}]}""";
        assertThat(FileMemoryStore.mergeProjectIndex(remote, local, id -> id != 3))
                .contains("\"Neu\"", "\"Remote\"").doesNotContain("\"Alt\"", "Gelöscht");

        assertThat(FileMemoryStore.mergeText("Basis", "Basis\n\nNachtrag")).isEqualTo("Basis\n\nNachtrag");
        assertThat(FileMemoryStore.mergeText("Basis\n\nA", "Basis\n\nB"))
                .startsWith("Basis\n\nB").contains("Konflikt", "Basis\n\nA");
    }

    @Test
    void secondSaveWithSameReferenceGetsHintAndUniqueId() {
        FileMemoryStore store = store(ANNA);
        long first = id(store.save("A", "a", null, null, null, "PR-7", null, 1_000));
        String second = store.save("B", "b", null, null, null, "pr-7", null, 1_000);
        assertThat(id(second)).isGreaterThan(first);
        assertThat(second).contains("#" + first);
    }
}
