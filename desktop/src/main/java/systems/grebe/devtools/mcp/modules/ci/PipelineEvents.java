package systems.grebe.devtools.mcp.modules.ci;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import systems.grebe.devtools.mcp.core.EventSource;
import systems.grebe.devtools.mcp.core.ToolRegistry;
import systems.grebe.devtools.mcp.modules.ci.spi.CiSystem;

/**
 * Ereignistyp {@code pipeline.finished}: ein Build bzw. eine Pipeline ist fertig (erfolgreich, fehlgeschlagen,
 * abgebrochen …). Wird derselbe Build wiederholt, meldet ein neuer Endstatus ein neues Ereignis.
 */
@Component
public class PipelineEvents implements EventSource {

    private final ToolRegistry registry;
    private final CiModule module;

    public PipelineEvents(ToolRegistry registry, CiModule module) {
        this.registry = registry;
        this.module = module;
    }

    @Override
    public String name() {
        return "pipeline.finished";
    }

    @Override
    public String title() {
        return "Pipeline beendet";
    }

    @Override
    public String description() {
        return "Ein Build bzw. eine Pipeline des CI-Systems ist fertig – mit Status, Branch, Commit und Link.";
    }

    @Override
    public String moduleId() {
        return CiModule.ID;
    }

    @Override
    public String tool() {
        return "ci_list";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return EventSource.stringProperties(Map.of(
                "branch", "Nur dieser Branch; 'current' = aktueller Branch des lokalen Repositories",
                "repository", "Lokales Repository wie bei ci_* (Standard: das Standard-Repository)",
                "project", "Projekt im CI-System, falls kein lokales Repository",
                "provider", "CI-System (z.B. github, gitlab, jenkins)"));
    }

    @Override
    public Map<String, Object> payloadSchema() {
        Map<String, Object> s = Map.of("type", "string");
        return Map.of("type", "object", "required", List.of("key", "status", "project"), "properties", Map.of(
                "key", s, "status", s, "project", s, "name", s, "ref", s, "commit", s, "url", s,
                "durationSeconds", Map.of("type", "integer")));
    }

    @Override
    public List<Occurrence> scan(Map<String, Object> arguments) {
        CiEnvironment env = new CiEnvironment(module.providers(), registry.config(CiModule.ID));
        CiEnvironment.Target t = env.target(arg(arguments, "provider"), arg(arguments, "repository"),
                arg(arguments, "project"), null);
        String ref = CiTools.branch(t, arg(arguments, "branch"));
        return t.system().builds(new CiSystem.BuildQuery(t.project(), ref, null, null, 30)).stream()
                .filter(b -> b.status() != null && b.status().finished())
                .map(b -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("key", b.key());
                    data.put("status", b.status().label());
                    data.put("project", t.project());
                    data.put("name", b.name());
                    data.put("ref", b.ref());
                    data.put("commit", b.commit());
                    data.put("url", b.url());
                    data.put("durationSeconds", b.durationSeconds());
                    data.values().removeIf(java.util.Objects::isNull);
                    return new Occurrence(b.key() + ":" + b.status().label(), data);
                }).toList();
    }

    @Override
    public Map<String, Object> channelArguments() {
        return registry.config(CiModule.ID).getBoolean(CiModule.NOTIFY_CHANNEL) ? Map.of("branch", "current") : null;
    }

    @Override
    public String channelText(Map<String, Object> data) {
        return "Pipeline fertig: " + data.get("status") + " – " + data.getOrDefault("name", data.get("key"))
                + (data.containsKey("ref") ? " (" + data.get("ref") + ")" : "") + " in " + data.get("project")
                + (data.containsKey("url") ? "\nLink: " + data.get("url") : "")
                + "\nDetails: ci_get(build=\"" + data.get("key") + "\", project=\"" + data.get("project") + "\")";
    }

    static String arg(Map<String, Object> arguments, String key) {
        return arguments.get(key) instanceof String s && !s.isBlank() ? s : null;
    }
}
