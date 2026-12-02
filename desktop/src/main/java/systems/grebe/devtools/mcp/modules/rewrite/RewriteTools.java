package systems.grebe.devtools.mcp.modules.rewrite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.openrewrite.ExecutionContext;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.Result;
import org.openrewrite.SourceFile;
import org.openrewrite.config.CompositeRecipe;
import org.openrewrite.internal.InMemoryLargeSourceSet;
import org.openrewrite.java.JavaParser;
import org.openrewrite.java.style.Autodetect;
import org.openrewrite.tree.ParseError;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import systems.grebe.devtools.mcp.core.ToolHints;
import systems.grebe.devtools.mcp.core.Workspaces;

/** Wendet die aktivierten OpenRewrite-Regeln auf Java-Dateien eines Repositories an. */
@ToolHints(destructive = false, idempotent = true, openWorld = false)
public class RewriteTools {

    private final Workspaces repositories;
    private final List<RewriteRule> rules;

    RewriteTools(Workspaces repositories, List<RewriteRule> rules) {
        this.repositories = repositories;
        this.rules = rules;
    }

    @Tool(name = "run", description = "Formatiert Java-Dateien mit den in der DevTools-App aktivierten OpenRewrite-Regeln "
            + "und schreibt sie zurück. Ohne 'paths' = die gestagten .java-Dateien (Pre-Commit): vor jedem Commit "
            + "aufrufen; vollständig gestagte Dateien werden danach neu gestagt. dryRun=true zeigt nur den Diff.")
    public String run(
            @ToolParam(required = false, description = "Repository-Name (Ordnername) oder Pfad; leer = einziges freigegebenes") String repository,
            @ToolParam(required = false, description = "Relative Pfade von .java-Dateien; leer = alle gestagten") List<String> paths,
            @ToolParam(required = false, description = "true = nichts schreiben, nur den Diff liefern") Boolean dryRun) {
        if (rules.isEmpty()) {
            return "Keine OpenRewrite-Regel aktiv – in der DevTools-App im Modul OpenRewrite auswählen.";
        }
        boolean preview = Boolean.TRUE.equals(dryRun);
        Path root = repositories.resolve(repository, null);
        if (!preview) {
            Workspaces.requireWritable(root);
        }
        try (Git git = Git.open(root.toFile())) {
            Status status = git.status().call();
            Set<String> staged = new LinkedHashSet<>(status.getAdded());
            staged.addAll(status.getChanged());
            Set<String> targets = new LinkedHashSet<>();
            if (paths == null || paths.isEmpty()) {
                staged.stream().filter(p -> p.endsWith(".java")).forEach(targets::add);
            } else {
                paths.forEach(p -> targets.add(Workspaces.relativePath(root, p)));
            }
            targets.removeIf(p -> !p.endsWith(".java") || !Files.isRegularFile(root.resolve(p)));
            if (targets.isEmpty()) {
                return "Keine .java-Dateien zu formatieren" + (paths == null || paths.isEmpty() ? " (nichts gestagt)." : ".");
            }

            Outcome out = rewrite(rules, targets.stream().map(root::resolve).toList(), root);
            if (out.results().isEmpty()) {
                return "Alles schon formatiert (" + targets.size() + " Datei(en) geprüft)." + out.skippedNote();
            }
            StringBuilder sb = new StringBuilder();
            if (preview) {
                sb.append(out.results().size()).append(" Datei(en) würden geändert:\n");
                out.results().forEach(r -> sb.append(r.diff()).append('\n'));
                return sb.append(out.skippedNote()).toString().strip();
            }
            List<String> restaged = new ArrayList<>();
            List<String> partial = new ArrayList<>();
            for (Result r : out.results()) {
                SourceFile after = r.getAfter();
                String rel = after.getSourcePath().toString().replace('\\', '/');
                Charset cs = after.getCharset() == null ? StandardCharsets.UTF_8 : after.getCharset();
                Files.writeString(root.resolve(rel), after.printAll(), cs);
                if (staged.contains(rel)) {
                    // teilweise gestagt: neu stagen nähme ungestagte Änderungen mit in den Commit
                    (status.getModified().contains(rel) ? partial : restaged).add(rel);
                }
            }
            if (!restaged.isEmpty()) {
                var add = git.add();
                restaged.forEach(add::addFilepattern);
                add.call();
            }
            sb.append(out.results().size()).append(" Datei(en) formatiert (").append(String.join(", ", ruleNames()))
                    .append("):\n");
            out.results().forEach(r -> sb.append("- ").append(r.getAfter().getSourcePath()).append('\n'));
            if (!restaged.isEmpty()) {
                sb.append("Neu gestagt: ").append(restaged.size()).append(" Datei(en).\n");
            }
            if (!partial.isEmpty()) {
                sb.append("Nur teilweise gestagt, daher NICHT neu gestagt (Formatierung nur im Arbeitsverzeichnis): ")
                        .append(String.join(", ", partial)).append('\n');
            }
            return sb.append(out.skippedNote()).toString().strip();
        } catch (GitAPIException e) {
            throw new IllegalStateException("Git-Fehler: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private List<String> ruleNames() {
        return rules.stream().map(r -> r.label).toList();
    }

    record Outcome(List<Result> results, List<String> skipped) {
        String skippedNote() {
            return skipped.isEmpty() ? "" : "\nNicht lesbar, übersprungen: " + String.join(", ", skipped);
        }
    }

    /**
     * Parst die Dateien, übernimmt den Stil (Einrückung, Import-Reihenfolge …) aus ihnen selbst und wendet die Regeln an.
     * shortcut: Stil nur aus den übergebenen Dateien erkannt, nicht aus dem ganzen Projekt – bei schiefen Ergebnissen
     * auf eine Stichprobe des Projekts umstellen.
     */
    static Outcome rewrite(List<RewriteRule> rules, List<Path> files, Path root) {
        ExecutionContext ctx = new InMemoryExecutionContext(e -> { });
        List<SourceFile> parsed = JavaParser.fromJavaVersion().build().parse(files, root, ctx).toList();
        List<String> skipped = parsed.stream().filter(ParseError.class::isInstance)
                .map(sf -> sf.getSourcePath().toString()).toList();
        List<SourceFile> sources = parsed.stream().filter(sf -> !(sf instanceof ParseError)).toList();
        Autodetect.Detector detector = Autodetect.detector();
        sources.forEach(detector::sample);
        Autodetect style = detector.build();
        sources = sources.stream().<SourceFile>map(sf -> sf.withMarkers(sf.getMarkers().add(style))).toList();
        return new Outcome(apply(rules, sources, ctx), skipped);
    }

    static List<Result> apply(List<RewriteRule> rules, List<SourceFile> sources, ExecutionContext ctx) {
        Recipe recipe = new CompositeRecipe(rules.stream().map(r -> r.recipe.get()).toList());
        return recipe.run(new InMemoryLargeSourceSet(sources), ctx).getChangeset().getAllResults().stream()
                .filter(r -> r.getAfter() != null).toList();
    }
}
