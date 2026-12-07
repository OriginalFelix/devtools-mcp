package systems.grebe.devtools.mcp.ui;

import java.io.File;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;
import systems.grebe.devtools.mcp.cockpit.AgentSession;
import systems.grebe.devtools.mcp.cockpit.CockpitModule;
import systems.grebe.devtools.mcp.cockpit.SessionWorktree;
import systems.grebe.devtools.mcp.cockpit.StageRun;
import systems.grebe.devtools.mcp.core.ModuleConfig;

/**
 * Agent-Cockpit: ACP-Sessions links, rechts Verlauf und Stage View der gewählten Session, unten die Eingabe.
 */
public class CockpitView extends BorderPane {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd.MM. HH:mm").withZone(ZoneId.systemDefault());

    private final Supplier<ModuleConfig> config;
    private final AgentSession.DevtoolsMcp mcp;
    private final Window owner;
    private final ListView<AgentSession> sessions = new ListView<>();
    private final ListView<AgentSession.Entry> transcript = new ListView<>();
    private final GridPane stages = new GridPane();
    private final TextArea input = new TextArea();
    private final Button send = new Button("Senden", new FontIcon("fth-send"));
    private final Button cancel = new Button("Abbrechen", new FontIcon("fth-square"));
    private final Button end = new Button("Beenden", new FontIcon("fth-power"));
    private final Button removeButton = new Button(null, new FontIcon("fth-trash-2"));
    private final AtomicBoolean refreshQueued = new AtomicBoolean();
    /** Alle Sessions, auch für den Shutdown-Hook (außerhalb des FX-Threads). */
    private final List<AgentSession> all = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.Map<AgentSession, SessionWorktree> worktrees = new java.util.concurrent.ConcurrentHashMap<>();
    private static final DateTimeFormatter BRANCH_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
            .withZone(ZoneId.systemDefault());

    public CockpitView(Supplier<ModuleConfig> config, AgentSession.DevtoolsMcp mcp, Window owner) {
        this.config = config;
        this.mcp = mcp;
        this.owner = owner;

        Button add = new Button("Neue Session…", new FontIcon("fth-plus"));
        add.getStyleClass().add("accent");
        add.setMaxWidth(Double.MAX_VALUE);
        add.setOnAction(e -> newSession());
        sessions.setCellFactory(lv -> new SessionCell());
        sessions.setPlaceholder(new Label("Keine Session"));
        sessions.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> refresh());
        VBox.setVgrow(sessions, Priority.ALWAYS);
        end.setMaxWidth(Double.MAX_VALUE);
        end.setTooltip(new Tooltip("Agent der gewählten Session beenden; Verlauf bleibt"));
        end.setOnAction(e -> selected().ifPresent(this::end));
        removeButton.setTooltip(new Tooltip("Session aus der Liste entfernen (beendet sie vorher)"));
        removeButton.setAccessibleText("Session entfernen");
        removeButton.setOnAction(e -> selected().ifPresent(this::remove));
        HBox.setHgrow(end, Priority.ALWAYS);
        HBox sessionActions = new HBox(6, end, removeButton);
        MenuItem endItem = new MenuItem("Beenden");
        endItem.setOnAction(e -> selected().ifPresent(this::end));
        MenuItem removeItem = new MenuItem("Entfernen");
        removeItem.setOnAction(e -> selected().ifPresent(this::remove));
        sessions.setContextMenu(new ContextMenu(endItem, removeItem));
        VBox left = new VBox(8, add, sessions, sessionActions);
        left.setPadding(new Insets(12));
        left.setPrefWidth(240);
        left.getStyleClass().add("cockpit-sessions");
        setLeft(left);

        transcript.setCellFactory(lv -> new EntryCell());
        transcript.setPlaceholder(new Label("Neue Session starten, dann einen Auftrag eingeben."));
        stages.getStyleClass().add("stage-grid");
        ScrollPane stageScroll = new ScrollPane(stages);
        stageScroll.setFitToWidth(true);
        TabPane tabs = new TabPane(new Tab("Verlauf", transcript), new Tab("Stage View", stageScroll));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        input.setPromptText("Auftrag an den Agenten (Strg/⌘+Enter sendet)");
        input.setPrefRowCount(3);
        input.setWrapText(true);
        input.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER && e.isShortcutDown()) {
                prompt();
            }
        });
        send.getStyleClass().add("accent");
        send.setOnAction(e -> prompt());
        cancel.setOnAction(e -> selected().ifPresent(AgentSession::cancel));
        HBox.setHgrow(input, Priority.ALWAYS);
        VBox buttons = new VBox(6, send, cancel);
        HBox bottom = new HBox(8, input, buttons);
        bottom.setPadding(new Insets(8, 12, 12, 12));
        bottom.setAlignment(Pos.BOTTOM_LEFT);
        setCenter(new BorderPane(tabs, null, null, bottom, null));

        Timeline tick = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> {
            if (selected().map(s -> s.runs().stream().anyMatch(r -> r.state() == StageRun.State.RUNNING)).orElse(false)) {
                renderStages();
            }
        }));
        tick.setCycleCount(Timeline.INDEFINITE);
        tick.play();
        // Agenten sind eigene Prozesse: beim Beenden der App mitbeenden
        Runtime.getRuntime().addShutdownHook(new Thread(() -> all.forEach(AgentSession::close)));
        refresh();
    }

    private java.util.Optional<AgentSession> selected() {
        return java.util.Optional.ofNullable(sessions.getSelectionModel().getSelectedItem());
    }

    private void newSession() {
        ModuleConfig c = config.get();
        List<AgentSession.Agent> agents = CockpitModule.agents(c);
        if (agents.isEmpty()) {
            new Alert(Alert.AlertType.INFORMATION, "Im Modul „Agent-Cockpit“ ist noch kein Agent eingetragen.")
                    .showAndWait();
            return;
        }
        ComboBox<AgentSession.Agent> agent = new ComboBox<>(FXCollections.observableArrayList(agents));
        agent.setConverter(new StringConverter<>() {
            @Override
            public String toString(AgentSession.Agent a) {
                return a == null ? "" : a.name() + (a.claudeCode() ? " (eingebaut)" : " (ACP)");
            }

            @Override
            public AgentSession.Agent fromString(String s) {
                return null;
            }
        });
        agent.getSelectionModel().selectFirst();
        AgentSession.Options defaults = CockpitModule.defaultOptions(c);
        ComboBox<String> model = new ComboBox<>(FXCollections.observableArrayList(CockpitModule.MODELS));
        model.setEditable(true); // auch volle Modellnamen
        model.setValue(defaults.model());
        model.setPromptText("Standard");
        ComboBox<String> effort = new ComboBox<>(FXCollections.observableArrayList(CockpitModule.EFFORTS));
        effort.setValue(defaults.effort());
        effort.setPromptText("Standard");
        Label hint = new Label();
        hint.getStyleClass().add("form-help");
        hint.setWrapText(true);
        agent.valueProperty().addListener((o, a, b) -> hint.setText(b != null && !b.claudeCode()
                ? "Externe ACP-Agenten bekommen Modell und Effort als _meta und dürfen es ignorieren – dann über die "
                + "Argumente des Agenten einstellen." : ""));
        TextField dir = new TextField(CockpitModule.workdir(c).toString());
        CheckBox worktree = new CheckBox("Eigener Worktree");
        worktree.setSelected(CockpitModule.worktreeByDefault(c));
        TextField branch = new TextField("cockpit/" + BRANCH_TIME.format(Instant.now()));
        branch.setPromptText("Branch, z.B. VFW-7081-review");
        Label repoInfo = new Label();
        repoInfo.getStyleClass().add("form-help");
        Runnable checkRepo = () -> {
            // shortcut: git rev-parse im FX-Thread – dauert Millisekunden; bei Netzlaufwerken in einen Thread verlegen
            Optional<Path> repo = new File(dir.getText()).isDirectory()
                    ? SessionWorktree.repoRoot(Path.of(dir.getText())) : Optional.empty();
            worktree.setDisable(repo.isEmpty());
            repoInfo.setText(repo.map(r -> "Worktree unter " + r.resolve(".claude/worktrees")).orElse("Kein Git-Repository"));
        };
        dir.textProperty().addListener((o, a, b) -> checkRepo.run());
        checkRepo.run();
        branch.disableProperty().bind(worktree.disabledProperty().or(worktree.selectedProperty().not()));
        Button browse = new Button(null, new FontIcon("fth-folder"));
        browse.setAccessibleText("Verzeichnis wählen");
        browse.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Arbeitsverzeichnis der Session");
            File current = new File(dir.getText());
            if (current.isDirectory()) {
                chooser.setInitialDirectory(current);
            }
            File chosen = chooser.showDialog(owner);
            if (chosen != null) {
                dir.setText(chosen.getPath());
            }
        });
        HBox.setHgrow(dir, Priority.ALWAYS);
        GridPane form = new GridPane(10, 8);
        form.addRow(0, new Label("Agent"), agent);
        form.addRow(1, new Label("Modell"), model);
        form.addRow(2, new Label("Effort"), effort);
        form.addRow(3, new Label("Verzeichnis"), new HBox(6, dir, browse));
        form.addRow(4, worktree, branch);
        form.add(repoInfo, 1, 5);
        form.add(hint, 0, 6, 2, 1);
        form.setPadding(new Insets(10));
        form.setPrefWidth(480);

        Dialog<ButtonType> d = new Dialog<>();
        d.initOwner(owner);
        d.setTitle("Neue Session");
        d.getDialogPane().setContent(form);
        ButtonType start = new ButtonType("Starten", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(start, ButtonType.CANCEL);
        d.getDialogPane().lookupButton(start).disableProperty().bind(
                javafx.beans.binding.Bindings.createBooleanBinding(() -> !new File(dir.getText()).isDirectory(),
                        dir.textProperty()));
        if (d.showAndWait().filter(start::equals).isEmpty()) {
            return;
        }
        boolean useWorktree = worktree.isSelected() && !worktree.isDisabled() && !branch.getText().isBlank();
        start(agent.getValue(), Path.of(dir.getText()), new AgentSession.Options(
                model.getEditor().getText(), effort.getValue()), useWorktree ? branch.getText() : null);
    }

    /** @param branch eigener Worktree auf diesem Branch, {@code null} = direkt im Verzeichnis */
    private void start(AgentSession.Agent agent, Path chosen, AgentSession.Options options, String branch) {
        Thread.ofVirtual().name("acp-connect").start(() -> {
            Path cwd = chosen;
            SessionWorktree wt = null;
            if (branch != null) { // Auschecken kann bei großen Repositories dauern: nicht im FX-Thread
                try {
                    wt = SessionWorktree.create(SessionWorktree.repoRoot(chosen).orElseThrow(), branch);
                    cwd = wt.cwdFor(chosen);
                } catch (RuntimeException ex) {
                    Platform.runLater(() -> new Alert(Alert.AlertType.ERROR, "Worktree konnte nicht angelegt werden:\n"
                            + ex.getMessage()).showAndWait());
                    return;
                }
            }
            AgentSession session = new AgentSession(agent, cwd, options, Clock.systemDefaultZone(),
                    this::askPermission, this::requestRefresh);
            if (wt != null) {
                worktrees.put(session, wt);
            }
            all.add(session);
            Platform.runLater(() -> {
                sessions.getItems().add(session);
                sessions.getSelectionModel().select(session);
            });
            try {
                session.connect(mcp);
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    remove(session);
                    new Alert(Alert.AlertType.ERROR, agent.name() + " konnte nicht gestartet werden:\n"
                            + ex.getMessage() + "\n\nBefehl: " + String.join(" ", agent.command())).showAndWait();
                });
            }
        });
    }

    /** Beendet den Agenten; Verlauf und Stage View bleiben, bis die Session entfernt wird. */
    private void end(AgentSession s) {
        boolean running = s.runs().stream().anyMatch(r -> r.state() == StageRun.State.RUNNING);
        if (running && new Alert(Alert.AlertType.CONFIRMATION, "In dieser Session läuft noch ein Auftrag. "
                + "Trotzdem beenden?", ButtonType.YES, ButtonType.NO).showAndWait().filter(ButtonType.YES::equals)
                .isEmpty()) {
            return;
        }
        Thread.ofVirtual().name("acp-close").start(s::close); // Prozessende kann dauern
    }

    private void remove(AgentSession s) {
        SessionWorktree wt = worktrees.remove(s);
        boolean dropWorktree = wt != null && new Alert(Alert.AlertType.CONFIRMATION, "Worktree " + wt.dir()
                + " auch entfernen?\n\nDer Branch " + wt.branch() + " bleibt. Mit nicht committeten Änderungen "
                + "lehnt git ab, dann bleibt der Worktree stehen.", ButtonType.YES, ButtonType.NO).showAndWait()
                .filter(ButtonType.YES::equals).isPresent();
        sessions.getItems().remove(s);
        all.remove(s);
        Thread.ofVirtual().name("acp-close").start(() -> {
            s.close();
            if (dropWorktree) {
                wt.remove().ifPresent(err -> Platform.runLater(() -> new Alert(Alert.AlertType.WARNING,
                        "Worktree nicht entfernt:\n" + err).showAndWait()));
            }
        });
    }

    private void prompt() {
        String text = input.getText().strip();
        AgentSession s = sessions.getSelectionModel().getSelectedItem();
        if (text.isEmpty() || s == null || !s.alive()) {
            return;
        }
        input.clear();
        s.prompt(text);
    }

    private CompletableFuture<String> askPermission(AgentSession.PermissionRequest req) {
        CompletableFuture<String> answer = new CompletableFuture<>();
        Platform.runLater(() -> {
            Dialog<String> d = new Dialog<>();
            d.initOwner(owner);
            d.setTitle("Freigabe");
            d.setHeaderText("Der Agent möchte: " + req.title());
            for (AgentSession.PermissionOption o : req.options()) {
                d.getDialogPane().getButtonTypes().add(new ButtonType(o.name(), o.kind().startsWith("allow")
                        ? ButtonBar.ButtonData.OK_DONE : ButtonBar.ButtonData.CANCEL_CLOSE));
            }
            if (req.options().isEmpty()) {
                d.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
            }
            d.setResultConverter(bt -> req.options().stream().filter(o -> o.name().equals(bt.getText()))
                    .map(AgentSession.PermissionOption::id).findFirst().orElse(null));
            answer.complete(d.showAndWait().orElse(null));
        });
        return answer;
    }

    /** Änderungen kommen aus dem Lese-Thread des Agenten, oft viele kleine Stücke: zusammenfassen. */
    private void requestRefresh() {
        if (refreshQueued.compareAndSet(false, true)) {
            try {
                Platform.runLater(() -> {
                    refreshQueued.set(false);
                    refresh();
                });
            } catch (IllegalStateException e) {
                // FX schon beendet (Shutdown-Hook)
            }
        }
    }

    private void refresh() {
        sessions.refresh();
        AgentSession s = sessions.getSelectionModel().getSelectedItem();
        transcript.getItems().setAll(s == null ? List.of() : s.transcript());
        if (!transcript.getItems().isEmpty()) { // shortcut: folgt immer dem Ende, auch wenn der Nutzer hochgescrollt hat
            transcript.scrollTo(transcript.getItems().size() - 1);
        }
        boolean running = s != null && s.runs().stream().anyMatch(r -> r.state() == StageRun.State.RUNNING);
        send.setDisable(s == null || !s.alive() || running);
        cancel.setDisable(!running);
        end.setDisable(s == null || !s.alive());
        removeButton.setDisable(s == null);
        renderStages();
    }

    private void renderStages() {
        stages.getChildren().clear();
        AgentSession s = sessions.getSelectionModel().getSelectedItem();
        if (s == null) {
            return;
        }
        Instant now = Instant.now();
        List<StageRun> runs = s.runs();
        stages.add(label("", "stage-head"), 0, 0);
        Map<String, Duration> avg = StageRun.averages(runs, now);
        Duration total = runs.stream().map(r -> r.duration(now)).reduce(Duration.ZERO, Duration::plus);
        stages.add(label("Ø je Art · Lauf Ø "
                + (runs.isEmpty() ? "–" : format(total.dividedBy(runs.size()))), "stage-avg"), 0, 1);
        int col = 1;
        for (String stage : StageRun.STAGES) {
            stages.add(label(stage, "stage-head"), col, 0);
            stages.add(label(avg.containsKey(stage) ? format(avg.get(stage)) : "–", "stage-avg"), col, 1);
            col++;
        }
        int row = 2;
        for (StageRun r : runs.reversed()) {
            String prompt = r.prompt().length() > 40 ? r.prompt().substring(0, 40) + "…" : r.prompt();
            Label head = label("#" + r.number() + "  " + TIME.format(r.started()) + "  " + format(r.duration(now))
                    + "\n" + prompt, "stage-run");
            head.getStyleClass().add(r.state().name().toLowerCase());
            stages.add(head, 0, row);
            Map<String, StageRun.Cell> cells = r.cells(now);
            col = 1;
            for (String stage : StageRun.STAGES) {
                StageRun.Cell c = cells.get(stage);
                Label cell = label(c == null ? "" : format(c.duration()) + (c.count() > 1 ? "\n" + c.count() + "×" : ""),
                        "stage-cell");
                cell.getStyleClass().add(c == null ? "empty" : c.state().name().toLowerCase());
                stages.add(cell, col++, row);
            }
            row++;
        }
    }

    private static Label label(String text, String style) {
        Label l = new Label(text);
        l.getStyleClass().add(style);
        l.setMaxWidth(Double.MAX_VALUE);
        l.setMaxHeight(Double.MAX_VALUE);
        GridPane.setHgrow(l, Priority.ALWAYS);
        GridPane.setFillWidth(l, true);
        return l;
    }

    /** Wie die Jenkins Stage View: 330ms, 2s, 2min 11s. */
    static String format(Duration d) {
        long ms = d.toMillis();
        if (ms < 1000) {
            return ms + "ms";
        }
        long s = d.toSeconds();
        return s < 60 ? s + "s" : s / 60 + "min " + s % 60 + "s";
    }

    private final class SessionCell extends ListCell<AgentSession> {
        @Override
        protected void updateItem(AgentSession s, boolean empty) {
            super.updateItem(s, empty);
            if (empty || s == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            Path name = s.cwd().getFileName();
            String options = s.options().toString();
            SessionWorktree wt = worktrees.get(s);
            setText(s.agent().name() + (options.isEmpty() ? "" : " · " + options) + "\n"
                    + (wt != null ? "⎇ " + wt.branch() : name == null ? s.cwd() : name) + (s.alive() ? "" : " · beendet"));
            setGraphic(null);
        }
    }

    private static final class EntryCell extends ListCell<AgentSession.Entry> {
        EntryCell() {
            setWrapText(true);
            setPrefWidth(0); // Umbruch an der Breite der Liste
        }

        @Override
        protected void updateItem(AgentSession.Entry e, boolean empty) {
            super.updateItem(e, empty);
            getStyleClass().removeIf(c -> c.startsWith("transcript-"));
            if (empty || e == null) {
                setText(null);
                return;
            }
            setText(switch (e.kind()) {
                case USER -> "Du: " + e.text();
                case TOOL -> "⚙ " + e.text();
                case FAILED -> "✖ " + e.text();
                default -> e.text();
            });
            getStyleClass().add("transcript-" + e.kind().name().toLowerCase());
        }
    }
}
