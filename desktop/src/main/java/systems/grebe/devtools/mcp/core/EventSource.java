package systems.grebe.devtools.mcp.core;

import java.util.List;
import java.util.Map;

/**
 * Ein Ereignistyp der MCP-Events-Extension ({@link EventService}), z.B. {@code pipeline.finished}. Die Quelle meldet nur
 * den aktuellen Stand; was davon neu ist, ermittelt der {@link EventService}.
 */
public interface EventSource {

    /** Stabiler Name des Typs; bei inkompatiblen Änderungen an den Schemas einen neuen Namen wählen. */
    String name();

    String title();

    String description();

    /** Modul und Tool, ohne die der Typ nicht angeboten wird (z.B. {@code ci} / {@code ci_list}). */
    String moduleId();

    String tool();

    /** JSON-Schema der Abo-Argumente. */
    Map<String, Object> inputSchema();

    /** JSON-Schema von {@link Occurrence#data()}. */
    Map<String, Object> payloadSchema();

    /**
     * Aktueller Stand, z.B. die letzten Pipelines. Gleiche {@link Occurrence#eventId()} = schon gemeldet; ein Ereignis
     * entsteht, sobald eine ID zum ersten Mal auftaucht.
     */
    List<Occurrence> scan(Map<String, Object> arguments);

    /**
     * Abo-Argumente, mit denen neue Ereignisse zusätzlich an Claude Code gemeldet werden (Channel über den stdio-Proxy,
     * {@link EventChannel}); {@code null}: nicht melden. Claude Code kennt die Events-Extension (noch) nicht.
     */
    default Map<String, Object> channelArguments() {
        return null;
    }

    /** Text der Channel-Nachricht für das Modell. */
    default String channelText(Map<String, Object> data) {
        return title() + ": " + data;
    }

    record Occurrence(String eventId, Map<String, Object> data) {
    }

    /** Einfaches Objekt-Schema mit optionalen String-Eigenschaften (Name → Beschreibung). */
    static Map<String, Object> stringProperties(Map<String, String> descriptions) {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        descriptions.forEach((k, v) -> props.put(k, Map.of("type", "string", "description", v)));
        return Map.of("type", "object", "properties", props, "additionalProperties", false);
    }
}
