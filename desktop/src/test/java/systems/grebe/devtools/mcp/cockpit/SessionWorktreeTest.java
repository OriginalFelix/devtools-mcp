package systems.grebe.devtools.mcp.cockpit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import systems.grebe.devtools.mcp.core.CommandRunner;

/** Worktree je Session gegen ein echtes Repository (braucht installiertes git). */
class SessionWorktreeTest {

    @TempDir
    Path tmp;

    @Test
    void createUseAndRemove() throws Exception {
        Path repo = tmp.toRealPath().resolve("repo"); // macOS: /var → /private/var, wie git es meldet
        Files.createDirectories(repo.resolve("sub"));
        Files.writeString(repo.resolve("sub/a.txt"), "a");
        git(repo, "init", "-q", "-b", "main");
        git(repo, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "add", ".");
        git(repo, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "commit", "-q", "-m", "init");

        assertThat(SessionWorktree.repoRoot(repo.resolve("sub"))).contains(repo);
        assertThat(SessionWorktree.repoRoot(tmp)).isEmpty();

        SessionWorktree wt = SessionWorktree.create(repo, "VFW-1/review");
        assertThat(wt.dir()).isEqualTo(repo.resolve(".claude/worktrees/VFW-1-review"));
        assertThat(wt.cwdFor(repo.resolve("sub")).resolve("a.txt")).exists();
        assertThatThrownBy(() -> SessionWorktree.create(repo, "VFW-1/review")) // schon ausgecheckt
                .isInstanceOf(IllegalStateException.class);

        Files.writeString(wt.dir().resolve("sub/a.txt"), "geändert");
        assertThat(wt.remove()).isPresent(); // nicht committet: git lehnt ab, nichts geht verloren
        assertThat(wt.dir()).exists();

        git(wt.dir(), "checkout", "--", ".");
        assertThat(wt.remove()).isEmpty();
        assertThat(wt.dir()).doesNotExist();
        // Branch bleibt und lässt sich wieder auschecken
        assertThat(SessionWorktree.create(repo, "VFW-1/review").dir()).exists();
        assertThatThrownBy(() -> SessionWorktree.create(repo, "kaputt..name"))
                .hasMessageContaining("Ungültiger Branch-Name");
    }

    private static void git(Path dir, String... args) {
        List<String> cmd = new java.util.ArrayList<>(List.of("git", "-C", dir.toString()));
        cmd.addAll(List.of(args));
        CommandRunner.Result r = CommandRunner.run(cmd, Duration.ofSeconds(30));
        assertThat(r.ok()).as(r.output()).isTrue();
    }
}
