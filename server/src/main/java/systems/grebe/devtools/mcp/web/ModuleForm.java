package systems.grebe.devtools.mcp.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.listbox.ListBox;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import systems.grebe.devtools.mcp.api.ModuleDescriptor;
import systems.grebe.devtools.mcp.core.ConfigField;
import systems.grebe.devtools.mcp.core.FieldType;

/**
 * Aufbau der Modulformulare wie {@code ui/ConfigForm} der Desktop-App: Felder von Provider-Gruppen (Jira, GitHub …)
 * stehen nicht untereinander, sondern je Gruppe auf einem Reiter – an der Stelle der ersten Gruppe, mit Beschriftungen
 * ohne den Gruppennamen davor.
 *
 * <p>Der Modulkatalog trägt die Gruppe nicht ({@code ConfigField.group} ist {@code @JsonIgnore}); sie ergibt sich aus
 * dem Muster von {@code ConfigGroup.fields}: Schalter {@code <id>.enabled} mit Beschriftung „&lt;Label&gt;: aktiv“,
 * Felder {@code <id>.<feld>} mit „&lt;Label&gt;: …“. So bleibt das Protokoll unverändert und ältere Apps passen auch.
 */
final class ModuleForm {

    private static final String ENABLED = "enabled";
    private static final String ACTIVE = ": aktiv";

    private ModuleForm() {
    }

    /** Gruppe (Anzeigename) je Feldschlüssel; Felder ohne Gruppe fehlen. */
    static Map<String, String> groups(List<ConfigField> schema) {
        Map<String, String> prefixes = new LinkedHashMap<>(); // "jira." -> "Jira"
        for (ConfigField f : schema) {
            if (f.type() == FieldType.BOOLEAN && f.key().endsWith("." + ENABLED) && f.label().endsWith(ACTIVE)) {
                prefixes.put(f.key().substring(0, f.key().length() - ENABLED.length()),
                        f.label().substring(0, f.label().length() - ACTIVE.length()));
            }
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (ConfigField f : schema) {
            prefixes.forEach((prefix, label) -> {
                if (f.key().startsWith(prefix) && f.label().startsWith(label + ": ")) {
                    out.put(f.key(), label);
                }
            });
        }
        return out;
    }

    /** Das Feld mit Beschriftung ohne Gruppennamen davor, für den Reiter der Gruppe. */
    static ConfigField shortLabel(ConfigField f, Map<String, String> groups) {
        String group = groups.get(f.key());
        if (group == null) {
            return f;
        }
        String label = f.label().substring(group.length() + 2);
        label = label.substring(0, 1).toUpperCase(Locale.ROOT) + label.substring(1);
        return new ConfigField(f.key(), label, f.type(), f.required(), f.defaultValue(), f.help(), f.options(),
                f.columns());
    }

    /** Die Zeilen (je Feldschlüssel) in Schema-Reihenfolge, Gruppen als Reiter an der Stelle der ersten. */
    static List<Component> layout(List<ConfigField> schema, Map<String, String> groups, Map<String, Component> rows) {
        List<Component> out = new ArrayList<>();
        TabSheet tabs = null;
        Map<String, VerticalLayout> pages = new LinkedHashMap<>();
        for (ConfigField f : schema) {
            String group = groups.get(f.key());
            if (group == null) {
                out.add(rows.get(f.key()));
                continue;
            }
            if (tabs == null) {
                tabs = new TabSheet();
                tabs.setWidthFull();
                tabs.getStyle().set("flex-shrink", "0"); // sonst staucht die Seitenspalte die Reiter samt eigener Scrollleiste
                out.add(tabs);
            }
            TabSheet sheet = tabs;
            pages.computeIfAbsent(group, g -> {
                VerticalLayout page = new VerticalLayout();
                page.setPadding(false);
                sheet.add(g, page);
                return page;
            }).add(rows.get(f.key()));
        }
        return out;
    }

    /** Suchfeld über der Modulliste, wie „Module filtern…“ in der Desktop-App. */
    static TextField filter(List<ModuleDescriptor> modules, ListBox<ModuleDescriptor> list) {
        TextField filter = new TextField();
        filter.setPlaceholder("Module filtern…");
        filter.setPrefixComponent(VaadinIcon.SEARCH.create());
        filter.setClearButtonVisible(true);
        filter.setWidthFull();
        filter.setValueChangeMode(ValueChangeMode.EAGER);
        filter.addValueChangeListener(e -> {
            String q = e.getValue().strip().toLowerCase(Locale.ROOT);
            ModuleDescriptor selected = list.getValue();
            List<ModuleDescriptor> shown = modules.stream()
                    .filter(m -> q.isEmpty() || m.displayName().toLowerCase(Locale.ROOT).contains(q)
                            || m.id().toLowerCase(Locale.ROOT).contains(q))
                    .toList();
            list.setItems(shown);
            if (shown.contains(selected)) {
                list.setValue(selected);
            }
        });
        return filter;
    }

    /** Beschreibung je Tool-Name. */
    static Map<String, String> toolDescriptions(ModuleDescriptor m) {
        Map<String, String> out = new LinkedHashMap<>();
        m.tools().forEach(t -> out.put(t.name(), t.description()));
        return out;
    }
}
