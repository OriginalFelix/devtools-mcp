package systems.grebe.devtools.mcp.cockpit;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import systems.grebe.devtools.mcp.core.CommandRunner;

/**
 * Eigener Git-Worktree je Cockpit-Session, damit parallele Agenten sich nicht gegenseitig die Arbeitskopie ändern.
 * Liegt unter {@code <repository>/.claude/worktrees/<branch>} (die Ablage, die {@code GitWorktrees} schon kennt).
 * Über das installierte {@code git}, JGit kann keine Worktrees anlegen.
 *
 * @param repo   Haupt-Repository
 * @param dir    Verzeichnis des Worktrees
 * @param branch Branch des Worktrees
 */
public record SessionWorktree(Path repo, Path dir, String branch) {

    private static final Duration TIMEOUT = Duration.ofMinutes(5); // große Repositories brauchen beim Auschecken

    /** Wurzel des Git-Repositories, in dem {@code dir} liegt; leer, wenn keines. */
    public static Optional<Path> repoRoot(Path dir) {
        CommandRunner.Result r = git(dir, "rev-parse", "--show-toplevel");
        return r.ok() ? Optional.of(Path.of(r.output().strip())) : Optional.empty();
    }

    /**
     * Legt den Worktree an: bestehender Branch wird ausgecheckt, sonst neu vom aktuellen Stand des Repositories.
     *
     * @throws IllegalStateException mit der Ausgabe von git, wenn es nicht klappt
     */
    public static SessionWorktree create(Path repo, String branch) {
        String b = branch.strip();
        if (!git(repo, "check-ref-format", "--branch", b).ok()) {
            throw new IllegalStateException("Ungültiger Branch-Name: " + b);
        }
        Path dir = repo.resolve(".claude").resolve("worktrees").resolve(b.replace('/', '-'));
        boolean exists = git(repo, "rev-parse", "--verify", "--quiet", "refs/heads/" + b).ok();
        CommandRunner.Result r = exists ? git(repo, "worktree", "add", dir.toString(), b)
                : git(repo, "worktree", "add", "-b", b, dir.toString());
        if (!r.ok()) {
            throw new IllegalStateException("git worktree add fehlgeschlagen:\n" + r.output().strip());
        }
        return new SessionWorktree(repo, dir, b);
    }

    /** Arbeitsverzeichnis im Worktree, das {@code chosen} im Haupt-Repository entspricht (Unterordner bleiben). */
    public Path cwdFor(Path chosen) {
        Path rel = repo.toAbsolutePath().normalize().relativize(chosen.toAbsolutePath().normalize());
        return rel.toString().isEmpty() || rel.startsWith("..") ? dir : dir.resolve(rel);
    }

    /**
     * Entfernt den Worktree ohne {@code --force}: mit nicht committeten Änderungen lehnt git ab, nichts geht verloren.
     * Der Branch bleibt.
     *
     * @return Fehlertext von git oder leer
     */
    public Optional<String> remove() {
        CommandRunner.Result r = git(repo, "worktree", "remove", dir.toString());
        return r.ok() ? Optional.empty() : Optional.of(r.output().strip());
    }

    private static CommandRunner.Result git(Path dir, String... args) {
        List<String> cmd = new java.util.ArrayList<>(List.of("git", "-C", dir.toString()));
        cmd.addAll(List.of(args));
        return CommandRunner.run(cmd, TIMEOUT);
    }
}
