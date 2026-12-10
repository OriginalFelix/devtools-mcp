package systems.grebe.devtools.mcp.modules.pr;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;
import systems.grebe.devtools.mcp.core.EventSource;
import systems.grebe.devtools.mcp.core.ToolRegistry;
import systems.grebe.devtools.mcp.modules.pr.spi.GitServer;

/**
 * Ereignistyp {@code pull_request.changed}: ein Pull/Merge Request ist neu, wurde aktualisiert (Push, Kommentar,
 * Review – soweit der Git-Server dafür den Zeitstempel {@code updated} setzt), ist kein Entwurf mehr, wurde gemergt
 * oder geschlossen.
 */
@Component
public class PullRequestEvents implements EventSource {

    private final ToolRegistry registry;
    private final PrModule module;

    public PullRequestEvents(ToolRegistry registry, PrModule module) {
        this.registry = registry;
        this.module = module;
    }

    @Override
    public String name() {
        return "pull_request.changed";
    }

    @Override
    public String title() {
        return "Pull Request geändert";
    }

    @Override
    public String description() {
        return "Ein Pull/Merge Request ist neu, wurde aktualisiert, gemergt oder geschlossen – mit Status, Branches und "
                + "Link.";
    }

    @Override
    public String moduleId() {
        return PrModule.ID;
    }

    @Override
    public String tool() {
        return "pr_list";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return EventSource.stringProperties(Map.of(
                "author", "Nur Pull Requests dieses Autors: me oder Benutzername",
                "target", "Nur Pull Requests in diesen Ziel-Branch",
                "repository", "Lokales Repository wie bei pr_* (Standard: das Standard-Repository)",
                "project", "Repository auf dem Git-Server, falls kein lokales Repository",
                "provider", "Git-Server (z.B. github, gitlab, bitbucket)"));
    }

    @Override
    public Map<String, Object> payloadSchema() {
        Map<String, Object> s = Map.of("type", "string");
        return Map.of("type", "object", "required", List.of("key", "state", "project"), "properties", Map.of(
                "key", s, "title", s, "state", s, "draft", Map.of("type", "boolean"), "author", s, "source", s,
                "target", s, "updated", s, "url", s, "project", s));
    }

    @Override
    public List<Occurrence> scan(Map<String, Object> arguments) {
        PrEnvironment env = new PrEnvironment(module.providers(), registry.config(PrModule.ID));
        PrEnvironment.Target t = env.target(arg(arguments, "provider"), arg(arguments, "repository"),
                arg(arguments, "project"), null);
        return t.server().list(new GitServer.PrQuery(t.project(), GitServer.State.ALL, arg(arguments, "author"), null,
                arg(arguments, "target"), 30)).stream().map(pr -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("key", pr.key());
                    data.put("title", pr.title());
                    data.put("state", pr.state());
                    data.put("draft", pr.draft());
                    data.put("author", pr.author());
                    data.put("source", pr.source());
                    data.put("target", pr.target());
                    data.put("updated", pr.updated());
                    data.put("url", pr.url());
                    data.put("project", t.project());
                    data.values().removeIf(Objects::isNull);
                    return new Occurrence(String.join(":", pr.key(), String.valueOf(pr.state()),
                            String.valueOf(pr.draft()), String.valueOf(pr.updated())), data);
                }).toList();
    }

    @Override
    public Map<String, Object> channelArguments() {
        return registry.config(PrModule.ID).getBoolean(PrModule.NOTIFY_CHANNEL) ? Map.of() : null;
    }

    @Override
    public String channelText(Map<String, Object> data) {
        return "Pull Request " + data.get("state") + (Boolean.TRUE.equals(data.get("draft")) ? " (Entwurf)" : "")
                + ": " + data.get("title") + " (" + data.get("key") + ")"
                + (data.containsKey("author") ? " von " + data.get("author") : "")
                + (data.containsKey("source") ? ", " + data.get("source") + " → " + data.get("target") : "")
                + (data.containsKey("url") ? "\nLink: " + data.get("url") : "")
                + "\nDetails: pr_get(pr=\"" + data.get("key") + "\", project=\"" + data.get("project") + "\")";
    }

    private static String arg(Map<String, Object> arguments, String key) {
        return arguments.get(key) instanceof String s && !s.isBlank() ? s : null;
    }
}
