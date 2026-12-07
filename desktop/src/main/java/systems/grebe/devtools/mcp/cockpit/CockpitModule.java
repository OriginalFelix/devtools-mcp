package systems.grebe.devtools.mcp.cockpit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;
import systems.grebe.devtools.mcp.core.CommandRunner;
import systems.grebe.devtools.mcp.core.ConfigField;
import systems.grebe.devtools.mcp.core.FieldType;
import systems.grebe.devtools.mcp.core.ModuleConfig;
import systems.grebe.devtools.mcp.core.ToolModule;

/**
 * Einstellungen des Agent-Cockpits: Ansicht (klassischer MCP-Modus oder Cockpit) und die ACP-Agenten, die das
 * Cockpit starten kann. Stellt selbst keine Tools bereit.
 */
@Component
public class CockpitModule implements ToolModule {

    public static final String ID = "cockpit";
    public static final String VIEW = "view";
    public static final String VIEW_MCP = "mcp";
    public static final String VIEW_COCKPIT = "cockpit";
    static final String AGENTS = "agents";
    static final String NAME = "name";
    static final String TYPE = "type";
    static final String TYPE_CLAUDE = "claude-code";
    static final String TYPE_ACP = "acp";
    static final String COMMAND = "command";
    static final String ARGS = "args";
    static final String WORKDIR = "workdir";
    static final String MODEL = "model";
    static final String WORKTREE = "worktree";
    static final String EFFORT = "effort";
    /** Vorschläge im Dialog; frei eingebbar (auch volle Modellnamen). */
    public static final java.util.List<String> MODELS = java.util.List.of("", "fable", "opus", "sonnet", "haiku");
    public static final java.util.List<String> EFFORTS = java.util.List.of("", "low", "medium", "high", "xhigh", "max");

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Agent-Cockpit";
    }

    @Override
    public String description() {
        return "Agenten über das Agent Client Protocol (ACP) starten und steuern – anbieterneutral: jeder Agent, der "
                + "ACP über stdio spricht (Gemini CLI …); Claude Code ist in Java eingebaut. Umschalten zwischen "
                + "MCP-Modus und Cockpit oben rechts im Fenster.";
    }

    @Override
    public boolean hasTools() {
        return false;
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    public int order() {
        return 5;
    }

    @Override
    public List<ConfigField> configSchema() {
        return List.of(
                ConfigField.of(VIEW, "Ansicht", FieldType.ENUM).withOptions(VIEW_MCP, VIEW_COCKPIT).withDefault(VIEW_MCP)
                        .withHelp("mcp = klassische Modulverwaltung, cockpit = Agent-Sessions mit Stage View."),
                ConfigField.records(AGENTS, "Agenten",
                        ConfigField.of(NAME, "Name", FieldType.STRING).asRequired(),
                        ConfigField.of(TYPE, "Art", FieldType.ENUM).withOptions(TYPE_CLAUDE, TYPE_ACP)
                                .withDefault(TYPE_CLAUDE)
                                .withHelp("claude-code = eingebaut in Java, steuert die claude-CLI direkt (kein Node, "
                                        + "kein Adapter); acp = beliebiger Agent, der ACP über stdio spricht."),
                        ConfigField.of(COMMAND, "Befehl", FieldType.STRING).asRequired()
                                .withHelp("claude-code: Pfad zur claude-CLI (z.B. claude); acp: Programm des Agenten, "
                                        + "z.B. gemini."),
                        ConfigField.of(ARGS, "Argumente", FieldType.STRING)
                                .withHelp("Durch Leerzeichen getrennt, z.B. --model sonnet (claude-code) oder "
                                        + "--experimental-acp (Gemini CLI)."))
                        .withDefault("[{\"name\":\"Claude Code\",\"type\":\"claude-code\",\"command\":\"claude\"}]"),
                ConfigField.of(WORKDIR, "Arbeitsverzeichnis", FieldType.DIRECTORY)
                        .withHelp("Vorschlag für neue Sessions. Leer = Home-Verzeichnis."),
                ConfigField.of(WORKTREE, "Eigener Worktree je Session", FieldType.BOOLEAN).withDefault("true")
                        .withHelp("Vorschlag für neue Sessions in Git-Repositories: der Agent arbeitet in "
                                + "<repo>/.claude/worktrees/<branch> statt in der Arbeitskopie."),
                ConfigField.of(MODEL, "Modell", FieldType.STRING)
                        .withHelp("Vorschlag für neue Sessions, z.B. fable, opus, sonnet, haiku oder ein voller "
                                + "Modellname. Leer = Standard des Agenten."),
                ConfigField.of(EFFORT, "Effort", FieldType.ENUM).withOptions(EFFORTS.toArray(String[]::new))
                        .withHelp("Vorschlag für neue Sessions. Leer = Standard des Agenten."));
    }

    @Override
    public List<ToolCallback> createTools(ModuleConfig config) {
        return List.of();
    }

    public static boolean cockpitView(ModuleConfig c) {
        return VIEW_COCKPIT.equals(c.getString(VIEW, VIEW_MCP));
    }

    public static AgentSession.Options defaultOptions(ModuleConfig c) {
        return new AgentSession.Options(c.getString(MODEL, ""), c.getString(EFFORT, ""));
    }

    public static boolean worktreeByDefault(ModuleConfig c) {
        return c.getBoolean(WORKTREE);
    }

    public static Path workdir(ModuleConfig c) {
        return Path.of(c.getString(WORKDIR, System.getProperty("user.home")));
    }

    public static List<AgentSession.Agent> agents(ModuleConfig c) {
        return c.getRecords(AGENTS).stream().filter(r -> !r.getOrDefault(COMMAND, "").isBlank())
                .map(r -> new AgentSession.Agent(r.getOrDefault(NAME, r.get(COMMAND)),
                        command(r.get(COMMAND), r.getOrDefault(ARGS, "")),
                        !TYPE_ACP.equals(r.getOrDefault(TYPE, TYPE_CLAUDE))))
                .toList();
    }

    /** shortcut: Argumente nur an Leerzeichen getrennt, ohne Anführungszeichen – reicht für übliche ACP-Starter. */
    static List<String> command(String program, String args) {
        List<String> cmd = new ArrayList<>();
        if (CommandRunner.WINDOWS) { // npx, gemini … sind unter Windows .cmd-Skripte
            cmd.addAll(List.of("cmd", "/c"));
        }
        cmd.add(program.strip());
        Arrays.stream(args.strip().split("\\s+")).filter(a -> !a.isEmpty()).forEach(cmd::add);
        return cmd;
    }
}
