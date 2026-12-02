package systems.grebe.devtools.mcp.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AttachmentType;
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
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;
import systems.grebe.devtools.mcp.api.Grants;
import systems.grebe.devtools.mcp.api.MediaTypes;
import systems.grebe.devtools.mcp.api.Permission;
import systems.grebe.devtools.mcp.backend.SkillCaller;
import systems.grebe.devtools.mcp.backend.account.AccountService;
import systems.grebe.devtools.mcp.backend.account.UserAccount;
import systems.grebe.devtools.mcp.backend.skills.SkillService;
import systems.grebe.devtools.mcp.modules.shares.ShareViews;
import systems.grebe.devtools.mcp.modules.skills.SkillViews;
import systems.grebe.devtools.mcp.web.WebLogin.AccountPrincipal;

/**
 * Skills des Benutzers, mit ihm geteilte und globale Vorlagen – wie der Tab „Skills“ der Desktop-App: Liste mit Suche
 * und Filtern, Inhalt samt Beschreibung, Kategorie und Tags bearbeiten, Zusatzdateien (Text bearbeiten, Anhänge
 * hochladen und herunterladen, entfernen), Historie, löschen und teilen; mit dem Recht „Vorlagen veröffentlichen“
 * als globale Vorlage veröffentlichen und zurückziehen. Änderungen an Vorlagen oder geteilten Skills legen – wie beim
 * LLM – eine persönliche Kopie an.
 */
@Route("skills")
@PageTitle("Skills – DevTools MCP")
@PermitAll
public class SkillsView extends VerticalLayout {

    private static final String ALL_CATEGORIES = "Alle Kategorien";
    private static final String NO_CATEGORY = "(ohne Kategorie)";
    private static final String ALL_SCOPES = "Eigene und global";
    private static final String ONLY_OWN = "Nur eigene";
    private static final String ONLY_GLOBAL = "Nur globale Vorlagen";
    private static final String ONLY_SHARED = "Nur mit mir geteilte";
    /** Wie der Standard der GraphQL-API ({@code maxContentChars}). */
    private static final int MAX_CONTENT = 100_000;

    private final SkillService skills;
    private final AccountService accounts;
    private final long userId;
    private final boolean admin;
    private final boolean canCreate;
    private final boolean canUpdate;
    private final boolean canWriteFile;
    private final boolean canRemoveFile;
    private final boolean canDelete;
    private final boolean canShare;

    private final TextField search = new TextField();
    private final Select<String> category = new Select<>();
    private final Select<String> scope = new Select<>();
    private final Span count = new Span();
    private final Grid<SkillViews.Summary> grid = new Grid<>();
    private List<SkillViews.Summary> all = List.of();

    private final VerticalLayout detail = new VerticalLayout();
    private final H3 title = new H3();
    private final Span meta = new Span();
    private final Span hint = new Span();
    private final TextField description = new TextField("Beschreibung");
    private final TextField skillCategory = new TextField("Kategorie");
    private final TextField tags = new TextField("Tags (kommagetrennt)");
    private final TextArea content = new TextArea("Inhalt");
    private final TextField note = new TextField("Notiz zur Änderung");
    private final Button save = new Button("Speichern");
    private final Button delete = new Button("Löschen");
    private final Button share = new Button("Teilen…");
    private final Button publish = new Button("Als Vorlage veröffentlichen");
    private final Button unpublish = new Button("Vorlage zurückziehen");
    private final Grid<SkillViews.File> files = new Grid<>();
    private final TextField filePath = new TextField("Pfad");
    private final TextArea fileContent = new TextArea("Dateiinhalt");
    private final Button saveFile = new Button("Datei speichern");
    private final Button removeFile = new Button("Datei entfernen");
    private final Grid<SkillViews.Revision> history = new Grid<>();

    /** Skill im Editor und Revision, auf der eine Änderung beruht; {@code null} = keiner gewählt. */
    private String current;
    private Integer currentRevision;

    public SkillsView(SkillService skills, AccountService accounts, AuthenticationContext auth) {
        this.skills = skills;
        this.accounts = accounts;
        this.userId = auth.getAuthenticatedUser(AccountPrincipal.class).orElseThrow().id();
        this.admin = auth.hasRole(Permission.TEMPLATES_PUBLISH.name());
        // wie die GraphQL-API: jede Änderung braucht das Recht auf das passende skills_*-Tool
        Grants grants = accounts.user(userId).orElseThrow().grants();
        this.canCreate = grants.tool("skills", "skills_create");
        this.canUpdate = grants.tool("skills", "skills_update");
        this.canWriteFile = grants.tool("skills", "skills_write_file");
        this.canRemoveFile = grants.tool("skills", "skills_remove_file");
        this.canDelete = grants.tool("skills", "skills_delete");
        this.canShare = grants.tool("skills", "skills_share");
        setSizeFull();

        search.setPlaceholder("Suchen (Name, Beschreibung, Tags)");
        search.setValueChangeMode(ValueChangeMode.LAZY);
        search.addValueChangeListener(e -> applyFilter());
        search.setClearButtonVisible(true);
        category.setItems(ALL_CATEGORIES);
        category.setValue(ALL_CATEGORIES);
        category.addValueChangeListener(e -> applyFilter());
        scope.setItems(ALL_SCOPES, ONLY_OWN, ONLY_GLOBAL, ONLY_SHARED);
        scope.setValue(ALL_SCOPES);
        scope.addValueChangeListener(e -> applyFilter());
        count.getStyle().set("color", "var(--lumo-secondary-text-color)");
        Button create = new Button("Neuer Skill", e -> create());
        create.addThemeVariants(ButtonVariant.PRIMARY);
        create.setVisible(canCreate);
        HorizontalLayout filters = new HorizontalLayout(search, category, scope, count);
        filters.setAlignItems(FlexComponent.Alignment.BASELINE);
        filters.setWrap(true);

        grid.addColumn(SkillViews.Summary::name).setHeader("Name").setAutoWidth(true)
                .setTooltipGenerator(SkillViews.Summary::description);
        grid.addColumn(SkillsView::scopeLabel).setHeader("Herkunft").setAutoWidth(true);
        grid.addColumn(s -> s.category() == null ? "" : s.category()).setHeader("Kategorie").setAutoWidth(true);
        grid.addColumn(SkillViews.Summary::revision).setHeader("Rev.").setAutoWidth(true);
        grid.addColumn(SkillViews.Summary::useCount).setHeader("Genutzt").setAutoWidth(true);
        grid.addColumn(s -> Ui.time(s.updatedAt())).setHeader("Geändert").setAutoWidth(true);
        grid.addSelectionListener(e -> e.getFirstSelectedItem().ifPresent(s -> show(s.name())));
        grid.setHeightFull();

        buildDetail();
        VerticalLayout list = new VerticalLayout(create, filters, grid);
        list.setPadding(false);
        SplitLayout split = new SplitLayout(list, detail);
        split.setSplitterPosition(40);
        split.setSizeFull();

        add(new H2("Skills"), new Paragraph("Skills sind Anleitungen, die das LLM nach gelösten Aufgaben anlegt und "
                + "bei passenden Aufgaben lädt. Eigene Skills lassen sich hier bearbeiten, teilen und löschen; "
                + "globale Vorlagen und mit dir geteilte Skills sind schreibgeschützt – Speichern legt eine "
                + "persönliche Kopie an." + (admin ? " Globale Vorlagen sehen alle Benutzer." : "")), split);
        refresh();
        showNone();
    }

    private void buildDetail() {
        meta.getStyle().set("color", "var(--lumo-secondary-text-color)").set("font-size", "var(--lumo-font-size-s)");
        hint.getStyle().set("color", "var(--lumo-warning-text-color, var(--lumo-secondary-text-color))")
                .set("font-size", "var(--lumo-font-size-s)");
        description.setWidthFull();
        skillCategory.setHelperText("Kleinbuchstaben, Ziffern und '-', z.B. software-development");
        tags.setWidthFull();
        HorizontalLayout catTags = new HorizontalLayout(skillCategory, tags);
        catTags.setWidthFull();
        catTags.setFlexGrow(1, tags);
        mono(content);
        content.setHeight("24rem");
        note.setWidthFull();
        description.setReadOnly(!canUpdate);
        skillCategory.setReadOnly(!canUpdate);
        tags.setReadOnly(!canUpdate);
        content.setReadOnly(!canUpdate);

        save.addThemeVariants(ButtonVariant.PRIMARY);
        save.addClickListener(e -> save());
        delete.addThemeVariants(ButtonVariant.ERROR);
        delete.addClickListener(e -> confirm("Skill löschen?", "„" + current + "“ samt Zusatzdateien, Freigaben und "
                + "Historie wird endgültig gelöscht.", "Löschen", () -> skills.delete(current), true));
        share.addClickListener(e -> share(current));
        publish.addClickListener(e -> confirm("Als globale Vorlage veröffentlichen?", "„" + current + "“ wird für "
                + "alle Benutzer sichtbar; eine bestehende Vorlage gleichen Namens wird mit deinem Stand "
                + "aktualisiert.", "Veröffentlichen", () -> skills.publish(current), false));
        unpublish.addThemeVariants(ButtonVariant.ERROR);
        unpublish.addClickListener(e -> confirm("Vorlage zurückziehen?", "Die globale Vorlage „" + current
                + "“ verschwindet; persönliche Kopien der Benutzer bleiben erhalten.", "Zurückziehen",
                () -> skills.unpublish(current), true));
        save.setVisible(canUpdate);
        delete.setVisible(canDelete);
        share.setVisible(canShare);
        publish.setVisible(admin);
        unpublish.setVisible(admin);
        HorizontalLayout actions = new HorizontalLayout(save, delete, share, publish, unpublish);
        actions.setWrap(true);

        files.addColumn(SkillViews.File::path).setHeader("Pfad").setFlexGrow(1);
        files.addColumn(f -> f.inline() ? "Text" : f.mediaType()).setHeader("Typ").setAutoWidth(true);
        files.addColumn(f -> MediaTypes.size(f.size())).setHeader("Größe").setAutoWidth(true);
        files.addColumn(f -> Ui.time(f.updatedAt())).setHeader("Geändert").setAutoWidth(true);
        files.addComponentColumn(f -> new Anchor(download(current, f), AttachmentType.DOWNLOAD, "Herunterladen"))
                .setAutoWidth(true);
        files.addSelectionListener(e -> e.getFirstSelectedItem().ifPresent(f -> {
            filePath.setValue(f.path());
            // Anhänge liegen in der Dateiablage – hier nur ersetzbar (Upload), nicht als Text bearbeitbar
            fileContent.setValue(f.inline() ? f.content() : "");
            fileContent.setReadOnly(!canWriteFile || !f.inline());
        }));
        files.setAllRowsVisible(true);
        filePath.setHelperText("Beginnt mit references/, templates/, scripts/ oder assets/, z.B. references/api.md");
        filePath.setWidthFull();
        mono(fileContent);
        fileContent.setHeight("14rem");
        saveFile.addClickListener(e -> change(() -> skills.writeFile(current, filePath.getValue(),
                fileContent.getValue(), noteOrNull(), MAX_CONTENT)));
        removeFile.addThemeVariants(ButtonVariant.ERROR);
        removeFile.addClickListener(e -> confirm("Datei entfernen?", "„" + filePath.getValue() + "“ wird aus „"
                + current + "“ entfernt.", "Entfernen", () -> skills.removeFile(current, filePath.getValue(),
                noteOrNull()), true));
        saveFile.setVisible(canWriteFile);
        removeFile.setVisible(canRemoveFile);
        Upload upload = new Upload(UploadHandler.toTempFile((metadata, file) -> {
            String path = filePath.getValue().isBlank()
                    ? "assets/" + metadata.fileName().replaceAll("[^A-Za-z0-9._-]", "_") : filePath.getValue();
            try {
                change(() -> skills.attachFile(current, path, file.toPath(), metadata.contentType(), noteOrNull()));
            } finally {
                Files.deleteIfExists(file.toPath());
            }
        }));
        upload.setDropAllowed(false);
        upload.setVisible(canWriteFile);
        Span uploadHelp = new Span("Hochladen hängt eine Datei als Anhang an – unter dem Pfad oben oder, ohne "
                + "Pfad, unter assets/<Dateiname>.");
        uploadHelp.getStyle().set("color", "var(--lumo-secondary-text-color)").set("font-size", "var(--lumo-font-size-s)");
        uploadHelp.setVisible(canWriteFile);
        HorizontalLayout fileActions = new HorizontalLayout(saveFile, removeFile, upload);
        fileActions.setAlignItems(FlexComponent.Alignment.CENTER);
        fileActions.setWrap(true);

        history.addColumn(SkillViews.Revision::revision).setHeader("Rev.").setAutoWidth(true);
        history.addColumn(r -> Ui.time(r.changedAt())).setHeader("Zeit").setAutoWidth(true);
        history.addColumn(SkillViews.Revision::action).setHeader("Aktion").setAutoWidth(true);
        history.addColumn(r -> r.changedBy() == null ? "" : r.changedBy()).setHeader("Von").setAutoWidth(true);
        history.addColumn(r -> r.note() == null ? "" : r.note()).setHeader("Notiz").setFlexGrow(1);
        history.addComponentColumn(r -> {
            Button take = new Button("In den Editor", e -> {
                description.setValue(r.description() == null ? "" : r.description());
                content.setValue(r.content() == null ? "" : r.content());
            });
            take.addThemeVariants(ButtonVariant.TERTIARY);
            take.setVisible(canUpdate);
            return take;
        }).setAutoWidth(true);
        history.setAllRowsVisible(true);

        detail.add(title, meta, hint, description, catTags, content, note, actions, new H3("Dateien"), files,
                filePath, fileContent, fileActions, uploadHelp, new H3("Historie"), history);
    }

    // ------------------------------------------------------------------ Verhalten

    /** Liste neu laden (Filter bleiben) und den Skill im Editor neu anzeigen; ohne E-Mail im Konto nur der Hinweis. */
    private void refresh() {
        Ui.run(() -> {
            all = as(skills::overview);
            String keep = category.getValue();
            TreeSet<String> cats = new TreeSet<>();
            all.forEach(s -> cats.add(s.category() == null ? NO_CATEGORY : s.category()));
            category.setItems(Stream.concat(Stream.of(ALL_CATEGORIES), cats.stream()).toList());
            category.setValue(keep != null && (keep.equals(ALL_CATEGORIES) || cats.contains(keep)) ? keep
                    : ALL_CATEGORIES);
            applyFilter();
        }, null);
        if (current != null) {
            show(current);
        }
    }

    private void applyFilter() {
        String q = search.getValue().strip().toLowerCase(Locale.ROOT);
        String cat = category.getValue();
        String sc = scope.getValue();
        List<SkillViews.Summary> shown = all.stream()
                .filter(s -> cat == null || cat.equals(ALL_CATEGORIES)
                        || (cat.equals(NO_CATEGORY) ? s.category() == null : cat.equals(s.category())))
                .filter(s -> sc == null || switch (sc) {
                    case ONLY_OWN -> !s.global() && !s.shared();
                    case ONLY_GLOBAL -> s.global();
                    case ONLY_SHARED -> s.shared();
                    default -> true;
                })
                .filter(s -> q.isEmpty() || s.name().toLowerCase(Locale.ROOT).contains(q)
                        || s.description().toLowerCase(Locale.ROOT).contains(q)
                        || s.tags().stream().anyMatch(t -> t.contains(q)))
                .toList();
        grid.setItems(shown);
        count.setText(shown.size() == all.size() ? all.size() + " Skill(s)"
                : shown.size() + " von " + all.size() + " Skill(s)");
    }

    private void show(String name) {
        Optional<SkillViews.Details> d = as(() -> skills.details(name));
        if (d.isEmpty()) {
            showNone();
            return;
        }
        SkillViews.Summary s = d.get().summary();
        boolean foreign = s.global() || s.shared();
        current = s.name();
        currentRevision = s.revision();
        title.setText(s.name());
        meta.setText(scopeLabel(s) + " · " + (s.tags().isEmpty() ? "" : "Tags: " + String.join(", ", s.tags()) + " · ")
                + (s.triggers().isEmpty() ? "" : "Registriert für: " + String.join(", ", s.triggers()) + " · ")
                + "Revision " + s.revision() + " · angelegt " + Ui.time(d.get().createdAt()) + " · geändert "
                + Ui.time(s.updatedAt()) + " · " + s.useCount() + "× geladen"
                + (s.lastUsedAt() == null ? "" : ", zuletzt " + Ui.time(s.lastUsedAt())));
        String h = scopeHint(s);
        hint.setText(h == null ? "" : h);
        hint.setVisible(h != null);
        description.setValue(s.description());
        skillCategory.setValue(s.category() == null ? "" : s.category());
        tags.setValue(String.join(", ", s.tags()));
        content.setValue(d.get().content());
        note.clear();
        files.setItems(d.get().files());
        filePath.clear();
        fileContent.clear();
        fileContent.setReadOnly(!canWriteFile);
        history.setItems(d.get().revisions());
        delete.setEnabled(!foreign);
        share.setEnabled(!foreign);
        publish.setEnabled(!foreign);
        unpublish.setEnabled(s.global());
        detail.setVisible(true);
    }

    private void showNone() {
        current = null;
        currentRevision = null;
        detail.setVisible(false);
    }

    private void create() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Neuer Skill");
        TextField name = new TextField("Name");
        name.setHelperText("Kleinbuchstaben, Ziffern und '-', z.B. heap-leak-analyse");
        TextField desc = new TextField("Beschreibung");
        desc.setHelperText("Ein Satz, wann der Skill greift: „Verwenden, wenn …“");
        TextField cat = new TextField("Kategorie");
        TextField tg = new TextField("Tags (kommagetrennt)");
        TextArea body = new TextArea("Inhalt");
        body.setValue("## Vorgehen\n\n1. ");
        mono(body);
        body.setHeight("14rem");
        VerticalLayout form = new VerticalLayout(name, desc, cat, tg, body);
        form.getChildren().forEach(c -> ((HasSize) c).setWidthFull());
        d.add(form);
        Button ok = new Button("Anlegen", e -> {
            String n = name.getValue().strip();
            if (change(() -> skills.create(n, desc.getValue(), body.getValue(), cat.getValue(), tagList(tg.getValue()),
                    MAX_CONTENT))) {
                d.close();
                show(n);
            }
        });
        ok.addThemeVariants(ButtonVariant.PRIMARY);
        d.getFooter().add(new Button("Abbrechen", e -> d.close()), ok);
        d.setWidth("40rem");
        d.open();
    }

    private void save() {
        String name = current;
        change(() -> skills.update(name, description.getValue(), content.getValue(), skillCategory.getValue(),
                tagList(tags.getValue()), noteOrNull(), currentRevision, MAX_CONTENT));
    }

    /** Freigaben des eigenen Skills: bestehende entfernen, Benutzer, Rolle oder alle hinzufügen. */
    private void share(String name) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Skill „" + name + "“ teilen");
        Grid<ShareViews.Share> list = new Grid<>();
        list.addColumn(s -> switch (s.target()) {
            case USER -> "Benutzer " + s.name();
            case ROLE -> "Rolle " + s.name();
            case ALL -> "Alle Benutzer";
        }).setHeader("Geteilt mit").setFlexGrow(1);
        list.addColumn(s -> Ui.time(s.createdAt())).setHeader("Seit").setAutoWidth(true);
        Runnable reload = () -> Ui.run(() -> list.setItems(as(() -> skills.shares(name))), null);
        list.addComponentColumn(s -> {
            Button remove = new Button("Entfernen", e -> {
                if (change(() -> skills.share(name, request(s.target(), s.name()), true))) {
                    reload.run();
                }
            });
            remove.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.ERROR);
            return remove;
        }).setAutoWidth(true);
        list.setAllRowsVisible(true);
        ComboBox<ShareViews.Candidate> target = new ComboBox<>("Teilen mit");
        target.setPlaceholder("Benutzer, Rolle oder alle");
        target.setItemLabelGenerator(c -> switch (c.target()) {
            case USER -> c.label() + " – " + c.name();
            case ROLE -> "Rolle " + c.label();
            case ALL -> "Alle Benutzer";
        });
        Ui.run(() -> target.setItems(as(skills::shareTargets)), null);
        Button add = new Button("Hinzufügen", e -> {
            ShareViews.Candidate c = target.getValue();
            if (c != null && change(() -> skills.share(name, request(c.target(), c.name()), false))) {
                target.clear();
                reload.run();
            }
        });
        HorizontalLayout addRow = new HorizontalLayout(target, add);
        addRow.setAlignItems(FlexComponent.Alignment.BASELINE);
        addRow.setWidthFull();
        addRow.setFlexGrow(1, target);
        Span help = new Span("Empfänger sehen immer den aktuellen Stand, schreibgeschützt; ändern sie einen geteilten "
                + "Skill, bekommen sie eine eigene Kopie.");
        help.getStyle().set("color", "var(--lumo-secondary-text-color)").set("font-size", "var(--lumo-font-size-s)");
        d.add(new VerticalLayout(list, addRow, help));
        d.getFooter().add(new Button("Schließen", e -> d.close()));
        d.setWidth("36rem");
        reload.run();
        d.open();
    }

    private static ShareViews.Request request(ShareViews.Target target, String name) {
        return switch (target) {
            case USER -> new ShareViews.Request(List.of(name), null, false);
            case ROLE -> new ShareViews.Request(null, List.of(name), false);
            case ALL -> new ShareViews.Request(null, null, true);
        };
    }

    /** Lädt eine Zusatzdatei (Text oder Anhang) als angemeldeter Benutzer über eine temporäre Datei herunter. */
    private DownloadHandler download(String skill, SkillViews.File f) {
        return event -> {
            Path tmp = Files.createTempFile("skill-file", null);
            try {
                as(() -> skills.exportFile(skill, f.path(), tmp));
                event.setFileName(f.path().substring(f.path().lastIndexOf('/') + 1));
                event.setContentType(f.mediaType());
                event.setContentLength(Files.size(tmp));
                Files.copy(tmp, event.getOutputStream());
            } finally {
                Files.deleteIfExists(tmp);
            }
        };
    }

    private void confirm(String header, String text, String confirmText, Supplier<String> action, boolean danger) {
        ConfirmDialog c = new ConfirmDialog(header, text, confirmText, e -> change(action));
        c.setCancelable(true);
        c.setCancelText("Abbrechen");
        if (danger) {
            c.setConfirmButtonTheme("error primary");
        }
        c.open();
    }

    /** Führt eine Änderung aus, meldet die Antwort des Backends und lädt Liste und Editor neu. */
    private boolean change(Supplier<String> action) {
        String[] message = new String[1];
        if (!Ui.run(() -> message[0] = as(action), null)) {
            return false;
        }
        Ui.ok(message[0]);
        refresh();
        return true;
    }

    private String noteOrNull() {
        return note.getValue().isBlank() ? null : note.getValue();
    }

    private static List<String> tagList(String text) {
        return Arrays.stream(text.split(",")).map(String::strip).filter(t -> !t.isEmpty()).toList();
    }

    private static void mono(TextArea area) {
        area.setWidthFull();
        area.getStyle().set("font-family", "var(--lumo-font-family-monospace, monospace)")
                .set("font-size", "var(--lumo-font-size-s)");
    }

    static String scopeLabel(SkillViews.Summary s) {
        return switch (s.scope()) {
            case GLOBAL -> "global";
            case COPY -> s.templateUpdated() ? "Kopie ⟳" : "Kopie";
            case OWN -> "eigen";
            case SHARED -> "geteilt";
        };
    }

    /** Hinweis im Detailbereich wie in der Desktop-App; {@code null} = keiner. */
    static String scopeHint(SkillViews.Summary s) {
        return switch (s.scope()) {
            case GLOBAL -> "Globale Vorlage – schreibgeschützt. Speichern legt eine persönliche Kopie an, die ab dann "
                    + "statt der Vorlage gilt.";
            case COPY -> s.currentTemplateRevision() == null
                    ? "Persönliche Kopie einer inzwischen zurückgezogenen Vorlage (Revision " + s.templateRevision() + ")."
                    : s.templateUpdated()
                    ? "Persönliche Kopie der Vorlage Revision " + s.templateRevision() + " – die Vorlage ist inzwischen "
                    + "bei Revision " + s.currentTemplateRevision() + ". Löschen der Kopie zeigt wieder die Vorlage."
                    : "Persönliche Kopie der globalen Vorlage (Revision " + s.templateRevision() + "); sie verdeckt die "
                    + "Vorlage. Löschen der Kopie zeigt wieder die Vorlage.";
            case SHARED -> "Geteilt von " + s.owner() + " – schreibgeschützt. Speichern legt eine persönliche Kopie "
                    + "an, die ab dann gilt.";
            case OWN -> null;
        };
    }

    /** Skills gehören der Konto-E-Mail – wie bei den Desktop-Apps über GraphQL. */
    private <T> T as(Supplier<T> body) {
        UserAccount user = accounts.user(userId).orElseThrow();
        return SkillCaller.as(user, body);
    }
}
