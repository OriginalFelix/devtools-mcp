package systems.grebe.devtools.mcp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import systems.grebe.devtools.mcp.core.ConfigField;
import systems.grebe.devtools.mcp.core.ConfigGroup;
import systems.grebe.devtools.mcp.core.FieldType;

/** Gruppen müssen sich aus dem Katalog (ohne {@code group}) genau so ergeben, wie {@link ConfigGroup#fields} sie baut. */
class ModuleFormTest {

    @Test
    void groupsFromConfigGroupPattern() {
        ConfigField plain = ConfigField.of("timeout", "Timeout", FieldType.INT);
        List<ConfigField> schema = new ArrayList<>(List.of(plain));
        schema.addAll(new ConfigGroup("jira", "Jira").fields(false,
                List.of(ConfigField.of("url", "Basis-URL", FieldType.URL))));
        schema.addAll(new ConfigGroup("github", "GitHub").fields(true, List.of()));
        // wie nach dem Weg über den Katalog: group fällt weg
        schema.replaceAll(f -> new ConfigField(f.key(), f.label(), f.type(), f.required(), f.defaultValue(), f.help(),
                f.options(), f.columns()));

        Map<String, String> groups = ModuleForm.groups(schema);

        assertEquals(Map.of("jira.enabled", "Jira", "jira.url", "Jira", "github.enabled", "GitHub"), groups);
        assertSame(plain, ModuleForm.shortLabel(plain, groups));
        assertEquals("Basis-URL", ModuleForm.shortLabel(schema.get(2), groups).label());
        assertEquals("Aktiv", ModuleForm.shortLabel(schema.get(1), groups).label());
    }
}
