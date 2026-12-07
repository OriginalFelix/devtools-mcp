package systems.grebe.devtools.mcp.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import systems.grebe.devtools.mcp.core.ToolModule;
import systems.grebe.devtools.mcp.core.ToolRegistry;
import systems.grebe.devtools.mcp.modules.feedback.FeedbackModule;
import systems.grebe.devtools.mcp.profile.Overrides;

/**
 * Freigegebene Hinweise des LLM (feedback_hint) aller Module als Tabelle, mit Schalter für das Tool und Entfernen.
 * Die Hinweise stehen in den Einstellungen des jeweiligen Moduls ({@link Overrides#HINT}).
 */
public class FeedbackView extends BorderPane {

    /** Ein Hinweis: Modul, Einstellungsschlüssel, Tool ({@code null} = Modul-Instructions), Text. */
    record Hint(ToolModule module, String key, String tool, String text) {
    }

    private final ToolRegistry registry;
    private final ObservableList<Hint> items = FXCollections.observableArrayList();
    private final TableView<Hint> table = new TableView<>(items);
    private final CheckBox enabled = new CheckBox("LLM darf Hinweise vorschlagen (feedback_hint)");

    public FeedbackView(ToolRegistry registry) {
        this.registry = registry;
        table.setPlaceholder(new Label("Noch keine Hinweise. Das LLM schlägt sie mit feedback_hint vor, "
                + "wirksam werden sie erst nach deiner Freigabe."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(col("Modul", 160, h -> h.module().displayName()));
        table.getColumns().add(col("Gilt für", 200, h -> h.tool() == null ? "Instructions des Moduls" : h.tool()));
        table.getColumns().add(col("Hinweis", 600, Hint::text));
        table.getColumns().forEach(c -> c.setReorderable(false));

        enabled.setOnAction(e -> registry.setModuleEnabled(FeedbackModule.ID, enabled.isSelected()));
        Button remove = new Button("Entfernen");
        var sel = table.getSelectionModel().selectedItemProperty();
        remove.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                () -> sel.get() == null || locked(sel.get()), sel));
        remove.setOnAction(e -> {
            Hint h = sel.get();
            registry.updateValues(h.module().id(), values -> {
                values.remove(h.key());
                return values;
            });
        });
        Label help = new Label("Freigegebene Hinweise werden an Tool-Beschreibung bzw. Modul-Instructions angehängt "
                + "und gelten für alle neuen Aufrufe und Sessions – auch wenn feedback_hint aus ist.");
        help.getStyleClass().add("form-help");
        help.setWrapText(true);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(8, enabled, spacer, remove);
        bar.setAlignment(Pos.CENTER_LEFT);
        VBox top = new VBox(6, bar, help);
        top.setPadding(new Insets(10, 12, 10, 12));
        setTop(top);
        setCenter(table);

        registry.addChangeListener(() -> Platform.runLater(this::refresh));
        refresh();
    }

    private void refresh() {
        Hint selected = table.getSelectionModel().getSelectedItem();
        List<Hint> hints = new ArrayList<>();
        for (ToolModule m : registry.modules()) {
            for (Map.Entry<String, String> e : registry.settings(m.id()).values().entrySet()) {
                if (Overrides.isHint(e.getKey()) && e.getValue() != null && !e.getValue().isBlank()) {
                    String tool = e.getKey().equals(Overrides.HINT) ? null
                            : e.getKey().substring(Overrides.HINT.length() + 1);
                    hints.add(new Hint(m, e.getKey(), tool, e.getValue()));
                }
            }
        }
        items.setAll(hints);
        if (selected != null) {
            items.stream().filter(h -> h.module().id().equals(selected.module().id()) && h.key().equals(selected.key()))
                    .findFirst().ifPresent(h -> table.getSelectionModel().select(h));
        }
        boolean present = registry.hasModule(FeedbackModule.ID);
        enabled.setSelected(present && registry.settings(FeedbackModule.ID).enabled());
        enabled.setDisable(!present || registry.lockedKeys(FeedbackModule.ID).contains(Overrides.ENABLED));
    }

    /** Vom Administrator gesperrte Hinweise kann der Nutzer nicht entfernen. */
    private boolean locked(Hint h) {
        return registry.lockedKeys(h.module().id()).contains(Overrides.HINT);
    }

    private static TableColumn<Hint, String> col(String title, double width, Function<Hint, String> value) {
        TableColumn<Hint, String> c = new TableColumn<>(title);
        c.setPrefWidth(width);
        c.setCellValueFactory(d -> new ReadOnlyStringWrapper(value.apply(d.getValue())));
        return c;
    }
}
