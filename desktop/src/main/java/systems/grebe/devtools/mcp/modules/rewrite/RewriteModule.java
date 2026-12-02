package systems.grebe.devtools.mcp.modules.rewrite;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;
import systems.grebe.devtools.mcp.core.ConfigField;
import systems.grebe.devtools.mcp.core.FieldType;
import systems.grebe.devtools.mcp.core.ModuleConfig;
import systems.grebe.devtools.mcp.core.ToolBeans;
import systems.grebe.devtools.mcp.core.ToolModule;
import systems.grebe.devtools.mcp.core.Workspaces;

/**
 * OpenRewrite: Formatierungs-Regeln auf Java-Quelltext. Jede Regel ist eine an-/abwählbare Gruppe; die App zeigt zur
 * gewählten Regel ein Vorher/Nachher-Beispiel. Das LLM ruft {@code rewrite_run} vor jedem Commit auf.
 */
@Component
public class RewriteModule implements ToolModule {

    static final String REPOSITORIES = "repositories";

    @Override
    public String id() {
        return "rewrite";
    }

    @Override
    public String displayName() {
        return "OpenRewrite (Formatierung)";
    }

    @Override
    public String description() {
        return "Formatiert Java-Quelltext mit OpenRewrite-Regeln (Imports, Einrückung, Leerzeichen, Leerzeilen …) – "
                + "automatisch vor jedem Commit der KI.";
    }

    @Override
    public String instructions() {
        return """
                Pre-Commit: Wenn `rewrite_run` angeboten wird, es vor JEDEM Commit (`git_commit` oder `git commit`) \
                ohne 'paths' für das Repository aufrufen – es formatiert die gestagten .java-Dateien mit den in der App \
                gewählten Regeln und stagt sie neu. Erst danach committen; meldet es nur teilweise gestagte Dateien, \
                den Nutzer darauf hinweisen. Nicht per Shell-Formatter (google-java-format, spotless …) ersetzen.""";
    }

    @Override
    public String briefInstructions() {
        return "Vor jedem Commit rewrite_run (ohne paths) aufrufen: formatiert die gestagten Java-Dateien und stagt sie neu.";
    }

    @Override
    public int order() {
        return 265;
    }

    @Override
    public Set<String> sharedDirectoryFields() {
        return Set.of(REPOSITORIES);
    }

    @Override
    public List<ConfigField> configSchema() {
        List<ConfigField> fields = new ArrayList<>(List.of(ConfigField.of(REPOSITORIES, "Repositories", FieldType.DIRECTORY_LIST)
                .withHelp("Git-Repositories oder Sammelordner; dazu die unter „Freigaben“ global freigegebenen.")));
        for (RewriteRule r : RewriteRule.values()) {
            fields.addAll(r.group().fields(r.enabledByDefault, List.of()));
        }
        return fields;
    }

    @Override
    public List<ToolCallback> createTools(ModuleConfig config) {
        List<RewriteRule> active = Arrays.stream(RewriteRule.values())
                .filter(r -> config.getBoolean(r.group().enabledKey())).toList();
        Workspaces repos = new Workspaces(config.getList(REPOSITORIES), d -> Files.exists(d.resolve(".git")),
                "Git-Repositories");
        return ToolBeans.callbacks(new RewriteTools(repos, active));
    }
}
