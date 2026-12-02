package systems.grebe.devtools.mcp.modules.rewrite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.Result;
import org.openrewrite.java.JavaParser;
import systems.grebe.devtools.mcp.core.ModuleConfig;
import systems.grebe.devtools.mcp.core.Workspaces;

import static org.assertj.core.api.Assertions.assertThat;

class RewriteToolsTest {

    /** Das Beispiel, das die App zur Regel zeigt, stimmt mit dem überein, was das Rezept wirklich tut. */
    @ParameterizedTest
    @EnumSource(RewriteRule.class)
    void exampleMatchesRecipe(RewriteRule rule) {
        var ctx = new InMemoryExecutionContext(e -> { throw new IllegalStateException(e); });
        List<Result> results = RewriteTools.apply(List.of(rule),
                JavaParser.fromJavaVersion().build().parse(ctx, rule.before).toList(), ctx);
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().getAfter().printAll()).isEqualTo(rule.after);
    }

    @Test
    void visibleMarksInvisibleWhitespace() {
        assertThat(RewriteRule.visible("a  \n\tb\n")).isEqualTo("a··\n→   b");
        assertThat(RewriteRule.visible("a")).isEqualTo("a   ⟵ kein Zeilenumbruch am Dateiende");
    }

    @Test
    void schemaHasOneGroupPerRuleWithExample() {
        var schema = new RewriteModule().configSchema();
        assertThat(schema).filteredOn(f -> f.group() != null).hasSize(RewriteRule.values().length)
                .allSatisfy(f -> assertThat(f.group().help()).contains("Vorher:", "Nachher:"));
        var defaults = ModuleConfig.of(schema, Map.of());
        assertThat(defaults.getBoolean("removeUnusedImports.enabled")).isTrue();
        assertThat(defaults.getBoolean("autoFormat.enabled")).isFalse();
    }

    @Test
    void preCommitFormatsStagedFilesAndRestagesThem(@TempDir Path repo) throws Exception {
        try (Git git = Git.init().setDirectory(repo.toFile()).call()) {
            Files.writeString(repo.resolve("Staged.java"), "import java.util.Map;\n\nclass Staged {   \n}");
            Files.writeString(repo.resolve("Partial.java"), "class Partial {\n}\n");
            Files.writeString(repo.resolve("Untouched.java"), "class Untouched {   \n}\n");
            git.add().addFilepattern("Staged.java").addFilepattern("Partial.java").call();
            // ungestagte Änderung obendrauf
            Files.writeString(repo.resolve("Partial.java"), "class Partial {  \n    int added;\n}\n");

            var tools = new RewriteTools(new Workspaces(List.of(repo.toString()), d -> true, "Repos"),
                    List.of(RewriteRule.REMOVE_UNUSED_IMPORTS, RewriteRule.REMOVE_TRAILING_WHITESPACE,
                            RewriteRule.EMPTY_NEWLINE_AT_EOF));

            String preview = tools.run(null, null, true);
            assertThat(preview).contains("würden geändert", "-import java.util.Map;");
            assertThat(Files.readString(repo.resolve("Staged.java"))).startsWith("import java.util.Map;");

            String out = tools.run(null, null, false);
            assertThat(out).contains("Staged.java", "Neu gestagt: 1", "NICHT neu gestagt", "Partial.java");
            assertThat(Files.readString(repo.resolve("Staged.java"))).isEqualTo("class Staged {\n}\n");
            assertThat(Files.readString(repo.resolve("Untouched.java"))).isEqualTo("class Untouched {   \n}\n");
            var status = git.status().call();
            assertThat(status.getModified()).doesNotContain("Staged.java").contains("Partial.java");
            assertThat(tools.run(null, null, false)).contains("Alles schon formatiert");
        }
    }

    @Test
    void keepsImportsOfUnresolvedProjectTypes(@TempDir Path repo) throws Exception {
        try (Git git = Git.init().setDirectory(repo.toFile()).call()) {
            String src = "import com.example.Foo;\n\nclass Uses {\n    Foo foo;\n}\n";
            Files.writeString(repo.resolve("Uses.java"), src);
            git.add().addFilepattern("Uses.java").call();
            var tools = new RewriteTools(new Workspaces(List.of(repo.toString()), d -> true, "Repos"),
                    List.of(RewriteRule.REMOVE_UNUSED_IMPORTS));
            tools.run(null, null, false);
            assertThat(Files.readString(repo.resolve("Uses.java"))).isEqualTo(src);
        }
    }
}
