package systems.grebe.devtools.mcp.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.splitlayout.SplitLayout;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;
import systems.grebe.devtools.mcp.api.Grants;
import systems.grebe.devtools.mcp.api.MediaTypes;
import systems.grebe.devtools.mcp.backend.SkillCaller;
import systems.grebe.devtools.mcp.backend.account.AccountService;
import systems.grebe.devtools.mcp.backend.account.UserAccount;
import systems.grebe.devtools.mcp.backend.memories.Memory;
import systems.grebe.devtools.mcp.backend.memories.MemoryService;
import systems.grebe.devtools.mcp.backend.shares.ShareStore;
import systems.grebe.devtools.mcp.modules.memories.MemoryViews;
import systems.grebe.devtools.mcp.modules.shares.ShareViews;
import systems.grebe.devtools.mcp.web.WebLogin.AccountPrincipal;

/**
 * Memories des Benutzers und die mit ihm geteilten: suchen (Text, Projekt, Skill), ansehen samt angehängter Dateien,
 * bearbeiten, löschen und teilen – wie im Tab „Memories“ der Desktop-App. Geteilte Memories anderer Benutzer sind
 * schreibgeschützt.
 */
@Route("memories")
@PageTitle("Memories – DevTools MCP")
@PermitAll
public class MemoriesView extends VerticalLayout {

    private static final int LIMIT = 200;

    private final MemoryService memories;
    private final ShareStore shares;
    private final AccountService accounts;
    private final long userId;
    /** Ohne Recht auf memories_update bzw. memories_delete nur temporäre Memories und Rückrufe – wie über GraphQL. */
    private final boolean canUpdate;
    private final boolean canDelete;
    private final boolean canShare;

    private final TextField search = new TextField();
    private final TextField projectFilter = new TextField();
    private final TextField skillFilter = new TextField();
    private final Span count = new Span();
    private final Grid<MemoryViews.Entry> grid = new Grid<>();

    private final VerticalLayout detail = new VerticalLayout();
    private final H3 title = new H3();
    private final Span meta = new Span();
    private final TextField titleField = new TextField("Titel");
    private final Select<MemoryViews.Type> type = new Select<>();
    private final TextField project = new TextField("Projekt");
    private final TextField skill = new TextField("Skill");
    private final TextField reference = new TextField("Bezug");
    private final TextField tags = new TextField("Tags");
    private final TextArea content = new TextArea("Inhalt");
    private final Grid<MemoryViews.File> files = new Grid<>();
    private final H3 filesTitle = new H3("Dateien");
    private final Button save = new Button("Speichern");
    private final Button share = new Button("Teilen…");
    private final Button delete = new Button("Löschen");

    /** Memory im Detailbereich; {@code null} = keine gewählt. */
    private MemoryViews.Entry current;

    public MemoriesView(MemoryService memories, ShareStore shares, AccountService accounts,
                        AuthenticationContext auth) {
        this.memories = memories;
        this.shares = shares;
        this.accounts = accounts;
        this.userId = auth.getAuthenticatedUser(AccountPrincipal.class).orElseThrow().id();
        Grants grants = accounts.user(userId).orElseThrow().grants();
        this.canUpdate = grants.tool("memories", "memories_update");
        this.canDelete = grants.tool("memories", "memories_delete");
        this.canShare = grants.tool("memories", "memories_share");
        setSizeFull();

        search.setPlaceholder("Suchen (Titel, Inhalt, Bezug, Projekt, Skill, Tags)");
        search.setWidth("24rem");
        projectFilter.setPlaceholder("Projekt");
        skillFilter.setPlaceholder("Skill");
        for (TextField f : List.of(search, projectFilter, skillFilter)) {
            f.setClearButtonVisible(true);
            f.setValueChangeMode(ValueChangeMode.LAZY);
            f.addValueChangeListener(e -> refresh());
        }
        count.getStyle().set("color", "var(--lumo-secondary-text-color)");
        HorizontalLayout toolbar = new HorizontalLayout(search, projectFilter, skillFilter, count,
                new Button("Aktualisieren", e -> refresh()));
        toolbar.setAlignItems(FlexComponent.Alignment.CENTER);

        grid.addColumn(m -> "#" + m.id()).setHeader("Nr.").setAutoWidth(true);
        grid.addColumn(m -> Ui.time(m.createdAt())).setHeader("Zeit").setAutoWidth(true);
        grid.addColumn(m -> MemoryViews.Type.orDefault(m.type()).label()).setHeader("Typ").setAutoWidth(true);
        grid.addColumn(m -> nz(m.project())).setHeader("Projekt").setAutoWidth(true);
        grid.addColumn(m -> nz(m.skill())).setHeader("Skill").setAutoWidth(true);
        grid.addColumn(m -> nz(m.reference())).setHeader("Bezug").setAutoWidth(true);
        grid.addColumn(m -> m.shared() ? m.title() + "  (von " + m.owner() + ")" : m.title()).setHeader("Titel")
                .setFlexGrow(1);
        grid.addSelectionListener(e -> e.getFirstSelectedItem().ifPresent(m -> show(m.id())));
        grid.setHeightFull();

        buildDetail();
        SplitLayout split = new SplitLayout(grid, detail);
        split.setSplitterPosition(50);
        split.setSizeFull();

        add(new H2("Memories"), new Paragraph("Was bei früheren Aktionen passiert ist – das LLM legt Memories mit "
                + "memories_save an und findet sie mit memories_search. Geteilte Memories anderer Benutzer sind "
                + "schreibgeschützt."), toolbar, split);
        refresh();
        showNone();
    }

    private void buildDetail() {
        meta.getStyle().set("color", "var(--lumo-secondary-text-color)").set("font-size", "var(--lumo-font-size-s)");
        type.setLabel("Typ");
        type.setItems(MemoryViews.Type.values());
        type.setItemLabelGenerator(MemoryViews.Type::label);
        tags.setHelperText("Kommagetrennt");
        content.setWidthFull();
        content.setHeight("22rem");
        content.getStyle().set("font-family", "var(--lumo-font-family-monospace, monospace)")
                .set("font-size", "var(--lumo-font-size-s)");
        FormLayout form = new FormLayout(titleField, type, project, skill, reference, tags);
        form.setColspan(titleField, 2);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("30rem", 2));

        save.addThemeVariants(ButtonVariant.PRIMARY);
        save.addClickListener(e -> save());
        share.addClickListener(e -> openShare(current));
        delete.addThemeVariants(ButtonVariant.ERROR);
        delete.addClickListener(e -> confirmDelete(current));
        share.setVisible(canShare);

        files.addColumn(MemoryViews.File::path).setHeader("Pfad").setFlexGrow(1);
        files.addColumn(f -> f.mediaType() + ", " + MediaTypes.size(f.size())).setHeader("Typ").setAutoWidth(true);
        files.addComponentColumn(this::fileActions).setAutoWidth(true);
        files.setAllRowsVisible(true);

        detail.add(title, meta, form, content, new HorizontalLayout(save, share, delete), filesTitle, files);
    }

    /** Liste neu laden; ohne E-Mail im Konto gibt es keine Memories – dann nur der Hinweis. */
    private void refresh() {
        Ui.run(() -> {
            List<MemoryViews.Entry> list = as(() -> memories.overview(search.getValue(), projectFilter.getValue(),
                    skillFilter.getValue(), LIMIT));
            grid.setItems(list);
            boolean filtered = !search.isEmpty() || !projectFilter.isEmpty() || !skillFilter.isEmpty();
            count.setText(list.size() + (list.size() == 1 ? " Memory" : " Memories")
                    + (filtered ? " gefunden" : list.size() >= LIMIT ? " (neueste)" : ""));
        }, null);
    }

    private void show(long id) {
        Optional<MemoryViews.Entry> d = as(() -> memories.details(id));
        if (d.isEmpty()) {
            showNone();
            return;
        }
        MemoryViews.Entry m = d.get();
        current = m;
        title.setText("#" + m.id() + "  " + m.title());
        meta.setText(metaLine(m));
        titleField.setValue(m.title());
        type.setValue(MemoryViews.Type.orDefault(m.type()));
        project.setValue(nz(m.project()));
        skill.setValue(nz(m.skill()));
        reference.setValue(nz(m.reference()));
        tags.setValue(String.join(", ", m.tags()));
        content.setValue(nz(m.content()));
        boolean editable = !m.shared() && (canUpdate || m.ephemeral());
        for (var f : List.of(titleField, project, skill, reference, tags)) {
            f.setReadOnly(!editable);
        }
        type.setReadOnly(!editable);
        content.setReadOnly(!editable);
        save.setVisible(editable);
        delete.setVisible(!m.shared() && (canDelete || m.ephemeral()));
        share.setEnabled(!m.shared() && !m.invocation());
        files.setItems(m.files());
        filesTitle.setVisible(!m.files().isEmpty());
        files.setVisible(!m.files().isEmpty());
        detail.setVisible(true);
    }

    private void showNone() {
        current = null;
        detail.setVisible(false);
    }

    private HorizontalLayout fileActions(MemoryViews.File f) {
        long id = current.id();
        HorizontalLayout actions = new HorizontalLayout();
        if (MediaTypes.textual(f.mediaType()) && f.size() <= MemoryService.VIEW_MAX) {
            Button view = new Button("Anzeigen", e -> viewFile(id, f.path()));
            view.addThemeVariants(ButtonVariant.TERTIARY);
            actions.add(view);
        }
        String name = f.path().substring(f.path().lastIndexOf('/') + 1);
        UserAccount user = accounts.user(userId).orElseThrow();
        // Inhalt über eine temporäre Datei, die beim Schließen des Streams verschwindet
        actions.add(new Anchor(DownloadHandler.fromInputStream(ev -> {
            Path tmp = Files.createTempFile("memory-", ".bin");
            try {
                SkillCaller.as(user, () -> memories.exportFile(id, f.path(), tmp));
            } catch (RuntimeException e) {
                Files.deleteIfExists(tmp);
                throw e;
            }
            return new DownloadResponse(Files.newInputStream(tmp, StandardOpenOption.DELETE_ON_CLOSE), name,
                    f.mediaType(), f.size());
        }), "Herunterladen"));
        if (!current.shared() && (canUpdate || current.ephemeral())) {
            Button remove = new Button("Entfernen", e -> confirm("Datei entfernen?", "„" + f.path()
                    + "“ wird von Memory #" + id + " entfernt.", "Entfernen",
                    () -> memories.removeFile(id, f.path(), !canUpdate)));
            remove.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.ERROR);
            actions.add(remove);
        }
        actions.setAlignItems(FlexComponent.Alignment.CENTER);
        return actions;
    }

    private void viewFile(long id, String path) {
        String[] text = new String[1];
        if (!Ui.run(() -> text[0] = as(() -> memories.viewFile(id, path)), null)) {
            return;
        }
        TextArea area = new TextArea();
        area.setValue(text[0]);
        area.setReadOnly(true);
        area.setSizeFull();
        area.getStyle().set("font-family", "var(--lumo-font-family-monospace, monospace)")
                .set("font-size", "var(--lumo-font-size-s)");
        Dialog d = new Dialog(area);
        d.setHeaderTitle(path);
        d.getFooter().add(new Button("Schließen", e -> d.close()));
        d.setWidth("60rem");
        d.setHeight("40rem");
        d.open();
    }

    private void save() {
        long id = current.id();
        List<String> tagList = Arrays.stream(tags.getValue().split(",")).map(String::strip)
                .filter(t -> !t.isEmpty()).toList();
        String[] message = new String[1];
        // leere Felder ("") leeren Projekt, Skill und Bezug
        if (Ui.run(() -> message[0] = as(() -> memories.update(id, titleField.getValue(), content.getValue(), null,
                type.getValue(), project.getValue(), skill.getValue(), reference.getValue(), tagList, !canUpdate,
                Memory.CONTENT_COLUMN)), null)) {
            Ui.ok(message[0]);
            refresh();
            show(id);
        }
    }

    private void confirmDelete(MemoryViews.Entry m) {
        long id = m.id();
        confirm("Memory löschen?", "Memory #" + id + " „" + m.title() + "“ wird samt Dateien und Freigaben "
                + "endgültig gelöscht.", "Löschen", () -> memories.delete(id, !canDelete));
    }

    private void confirm(String header, String text, String confirmText, Supplier<String> action) {
        long id = current.id();
        ConfirmDialog c = new ConfirmDialog(header, text, confirmText, e -> {
            String[] message = new String[1];
            if (Ui.run(() -> message[0] = as(action), null)) {
                Ui.ok(message[0]);
                refresh();
                show(id);
            }
        });
        c.setCancelable(true);
        c.setCancelText("Abbrechen");
        c.setConfirmButtonTheme("error primary");
        c.open();
    }

    // ------------------------------------------------------------------ Teilen

    /** Freigaben wie im ShareDialog der Desktop-App: bestehende entfernen, Benutzer, Rolle oder alle hinzufügen. */
    private void openShare(MemoryViews.Entry m) {
        long id = m.id();
        Grid<ShareViews.Share> currentShares = new Grid<>();
        currentShares.addColumn(MemoriesView::label).setHeader("Geteilt mit").setFlexGrow(1);
        currentShares.addComponentColumn(s -> {
            Button remove = new Button("Entfernen", e -> changeShare(id, s.target(), s.name(), true, currentShares));
            remove.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.ERROR);
            return remove;
        }).setAutoWidth(true);
        currentShares.setAllRowsVisible(true);
        currentShares.setEmptyStateText("Noch nicht geteilt.");

        ComboBox<ShareViews.Candidate> target = new ComboBox<>("Teilen mit");
        target.setPlaceholder("Benutzer, Rolle oder alle");
        target.setItemLabelGenerator(c -> switch (c.target()) {
            case USER -> c.label() + " – " + c.name();
            case ROLE -> "Rolle " + c.label();
            case ALL -> "Alle Benutzer";
        });
        Ui.run(() -> target.setItems(as(shares::candidates)), null);
        target.setWidthFull();
        Button add = new Button("Hinzufügen", e -> Optional.ofNullable(target.getValue()).ifPresent(c -> {
            changeShare(id, c.target(), c.name(), false, currentShares);
            target.clear();
        }));
        HorizontalLayout addRow = new HorizontalLayout(target, add);
        addRow.setAlignItems(FlexComponent.Alignment.BASELINE);
        addRow.setWidthFull();

        Dialog d = new Dialog(new VerticalLayout(currentShares, addRow, new Paragraph("Empfänger sehen immer den "
                + "aktuellen Stand, schreibgeschützt, in Suche und Übersicht.")));
        d.setHeaderTitle("Memory #" + id + " teilen");
        d.getFooter().add(new Button("Schließen", e -> d.close()));
        d.setWidth("32rem");
        reloadShares(id, currentShares);
        d.open();
    }

    private void changeShare(long id, ShareViews.Target target, String name, boolean revoke,
                             Grid<ShareViews.Share> currentShares) {
        ShareViews.Request request = switch (target) {
            case USER -> new ShareViews.Request(List.of(name), null, false);
            case ROLE -> new ShareViews.Request(null, List.of(name), false);
            case ALL -> new ShareViews.Request(null, null, true);
        };
        String[] message = new String[1];
        if (Ui.run(() -> message[0] = as(() -> memories.share(id, request, revoke)), null)) {
            Ui.ok(message[0]);
            reloadShares(id, currentShares);
        }
    }

    private void reloadShares(long id, Grid<ShareViews.Share> currentShares) {
        Ui.run(() -> currentShares.setItems(as(() -> memories.shares(id))), null);
    }

    private static String label(ShareViews.Share s) {
        return switch (s.target()) {
            case USER -> "Benutzer " + s.name();
            case ROLE -> "Rolle " + s.name();
            case ALL -> "Alle Benutzer";
        };
    }

    // ------------------------------------------------------------------ Hilfen

    private static String metaLine(MemoryViews.Entry m) {
        List<String> parts = new ArrayList<>();
        if (m.shared()) {
            parts.add("geteilt von " + m.owner());
        }
        parts.add(MemoryViews.Type.orDefault(m.type()).label());
        parts.add("angelegt " + Ui.time(m.createdAt()));
        if (m.updatedAt() != null && !m.updatedAt().equals(m.createdAt())) {
            parts.add("geändert " + Ui.time(m.updatedAt()));
        }
        return String.join(" · ", parts);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** Memories gehören der Konto-E-Mail – wie bei den Desktop-Apps über GraphQL. */
    private <T> T as(Supplier<T> body) {
        UserAccount user = accounts.user(userId).orElseThrow();
        return SkillCaller.as(user, body);
    }
}
