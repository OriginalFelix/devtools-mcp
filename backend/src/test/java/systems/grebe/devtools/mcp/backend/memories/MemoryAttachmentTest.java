package systems.grebe.devtools.mcp.backend.memories;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import systems.grebe.devtools.mcp.backend.blobs.BlobStore;
import systems.grebe.devtools.mcp.backend.skills.SkillTestSupport;
import systems.grebe.devtools.mcp.modules.memories.MemoryViews;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Dateien an Memories: beliebiger Inhalt in der Dateiablage des Benutzers, Rechte wie beim Ändern der Memory. */
class MemoryAttachmentTest {

    static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '7', 0, 1, 2, 3};

    @TempDir
    Path home;
    @TempDir
    Path work;

    ConfigurableApplicationContext context;
    MemoryService service;

    @BeforeEach
    void setUp() {
        context = SkillTestSupport.start(home);
        service = context.getBean(MemoryService.class);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private long save(MemoryViews.Type type) {
        String saved = service.save("Fehler analysiert", "Siehe Log.", type, null, null, null, List.of(), 5_000);
        return Long.parseLong(saved.replaceAll("^Memory #(\\d+).*$", "$1"));
    }

    private Path blob(String sha) {
        return home.resolve("blobs").resolve(BlobStore.dirName(SkillTestSupport.USER)).resolve(sha);
    }

    private static void age(Path p) throws Exception {
        Files.setLastModifiedTime(p, FileTime.from(Instant.now().minus(Duration.ofHours(1))));
    }

    @Test
    void attachViewExportReplaceAndRemove() throws Exception {
        long id = save(null);
        Path pdf = Files.write(work.resolve("Bericht 2026.pdf"), PDF);
        Path log = Files.writeString(work.resolve("server.log"), "ERROR boom");

        assertThat(service.attachFile(id, null, pdf, null, false))
                .contains("'Bericht_2026.pdf' (application/pdf, 12 B) an Memory #" + id + " angehängt");
        service.attachFile(id, "logs/server.log", log, null, false);

        MemoryViews.Entry e = service.details(id).orElseThrow();
        assertThat(e.files()).extracting(MemoryViews.File::path).containsExactly("Bericht_2026.pdf", "logs/server.log");
        assertThat(service.view(id)).contains("Dateien (memories_view mit file_path): Bericht_2026.pdf "
                + "(application/pdf, 12 B), logs/server.log (text/plain, 10 B)");
        assertThat(service.viewFile(id, "logs/server.log")).contains("ERROR boom");
        assertThat(service.viewFile(id, "Bericht_2026.pdf")).contains("Nicht als Text anzeigbar");

        Path out = work.resolve("out.pdf");
        service.exportFile(id, "Bericht_2026.pdf", out);
        assertThat(out).hasBinaryContent(PDF);

        // gleicher Pfad ersetzt und gibt den alten Inhalt frei
        String oldSha = service.file(id, "logs/server.log").orElseThrow().blob();
        age(blob(oldSha));
        assertThat(service.attachFile(id, "logs/server.log", Files.writeString(work.resolve("neu.log"), "OK"), null,
                false)).contains("ersetzt");
        assertThat(blob(oldSha)).doesNotExist();

        String logSha = service.file(id, "logs/server.log").orElseThrow().blob();
        age(blob(logSha));
        service.removeFile(id, "logs/server.log", false);
        assertThat(blob(logSha)).doesNotExist();
        assertThatThrownBy(() -> service.viewFile(id, "logs/server.log"))
                .hasMessageContaining("Vorhanden: Bericht_2026.pdf");

        // Löschen der Memory nimmt die Dateien mit
        String pdfSha = service.file(id, "Bericht_2026.pdf").orElseThrow().blob();
        age(blob(pdfSha));
        assertThat(service.delete(id, false)).contains("samt 1 Datei(en)");
        assertThat(blob(pdfSha)).doesNotExist();
    }

    @Test
    void temporaryOnlyProtectsPermanentMemories() throws Exception {
        long permanent = save(null);
        long temporary = save(MemoryViews.Type.TEMPORARY);
        Path log = Files.writeString(work.resolve("a.log"), "x");

        assertThatThrownBy(() -> service.attachFile(permanent, null, log, null, true))
                .hasMessageContaining("dauerhaft");
        assertThat(service.attachFile(temporary, null, log, null, true)).contains("angehängt");
        assertThat(service.removeFile(temporary, "a.log", true)).contains("entfernt");
    }

    @Test
    void searchFindsPassagesInAttachedTextFiles() throws Exception {
        long withLog = save(null);
        service.save("Heap-Analyse WildFly", "Nichts im Log.", null, null, null, null, List.of(), 5_000);
        String log = "Start ok\n\n" + "Rauschen ".repeat(100) + "\n\n"
                + "ERROR OutOfMemoryError im Metaspace nach Deployment von app.war\n\n" + "Ende ".repeat(100);
        service.attachFile(withLog, "server.log", Files.writeString(work.resolve("server.log"), log), null, false);
        service.attachFile(withLog, "bild.pdf", Files.write(work.resolve("bild.pdf"), PDF), null, false);

        String one = service.search("metaspace", null, null, null, null, null, null);
        assertThat(one).contains("1 Memory", "Passender Abschnitt aus server.log:", "OutOfMemoryError im Metaspace")
                .doesNotContain("Rauschen");

        // Datei-Abschnitt und Memory-Text zählen beide; der Treffer mit beiden Begriffen steht vorn
        String both = service.search("heap metaspace", null, null, null, null, null, null);
        assertThat(both).contains("Abschnitt aus server.log: ERROR OutOfMemoryError");
        assertThat(service.search("kommtnirgendsvor", null, null, null, null, null, null)).contains("Keine Memories");

        // Dateien von vor der Dateisuche werden beim Start eingelesen
        try (var con = context.getBean(javax.sql.DataSource.class).getConnection(); var st = con.createStatement()) {
            st.executeUpdate("update memory_file set search_text = null");
        }
        assertThat(service.search("deployment", null, null, null, null, null, null)).contains("Keine Memories");
        service.indexFiles();
        assertThat(service.search("deployment", null, null, null, null, null, null)).contains("server.log");
    }

    @Test
    void chunksAndBm25() {
        String text = ("a".repeat(400) + "\n\n").repeat(3) + "x".repeat(1_500);
        assertThat(Bm25.chunks(text)).allSatisfy(c -> assertThat(c.length()).isLessThanOrEqualTo(Bm25.CHUNK))
                .hasSize(6);
        assertThat(Bm25.tokens("ABC-123: Heap#Dump")).containsExactly("abc-123", "heap", "dump");
        double[] s = Bm25.scores(List.of(Bm25.tokens("heapdump heap"), Bm25.tokens("heap und viel anderes"),
                Bm25.tokens("nichts")), List.of("heap"));
        assertThat(s[0]).isGreaterThan(s[1]);
        assertThat(s[1]).isGreaterThan(0);
        assertThat(s[2]).isZero();
    }

    @Test
    void pathsStayRelative() {
        assertThat(MemoryService.normalizeFilePath(" logs\\a.log ")).isEqualTo("logs/a.log");
        for (String bad : new String[] {"../x", "/etc/passwd", "a//b", "a b.txt", ""}) {
            assertThatThrownBy(() -> MemoryService.normalizeFilePath(bad)).hasMessageContaining("Ungültiger Dateipfad");
        }
        assertThat(MemoryService.fileName(Path.of("/tmp/Über uns.png"))).isEqualTo("_ber_uns.png");
        assertThat(MemoryService.fileName(Path.of("/tmp/.."))).isEqualTo("datei");
    }
}
