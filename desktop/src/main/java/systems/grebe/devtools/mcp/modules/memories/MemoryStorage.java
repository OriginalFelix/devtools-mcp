package systems.grebe.devtools.mcp.modules.memories;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import systems.grebe.devtools.mcp.backend.memories.FileMemoryStore;
import systems.grebe.devtools.mcp.config.ModuleSettings;
import systems.grebe.devtools.mcp.config.SettingsStore;
import systems.grebe.devtools.mcp.core.ToolRegistry;
import systems.grebe.devtools.mcp.modules.shares.ShareViews;
import systems.grebe.devtools.mcp.remote.BackendMemories;

/**
 * Der Memory-Speicher, den Tools und Oberfläche sehen: leitet je nach Einstellung „Speicher“ des Moduls Memories an die
 * Datenbank ({@link BackendMemories}), ein lokales Verzeichnis oder ein Git-Repository ({@link FileMemoryStore}) weiter.
 * Die Einstellung wird bei jedem Aufruf gelesen – ein Wechsel wirkt sofort; vorhandene Memories werden dabei nicht
 * umgezogen.
 */
@Primary
@Component
public class MemoryStorage implements MemoryBackend {

    private final BackendMemories database;
    private final SettingsStore store;
    private final ObjectProvider<ToolRegistry> registry;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private Key key;
    private FileMemoryStore files;

    private record Key(String storage, Path dir, String url) {
    }

    // ToolRegistry per Provider: die Registry hängt über die Module selbst an diesem Speicher
    public MemoryStorage(BackendMemories database, SettingsStore store, ObjectProvider<ToolRegistry> registry) {
        this.database = database;
        this.store = store;
        this.registry = registry;
        database.addChangeListener(this::changed);
    }

    MemoryBackend current() {
        // wirksame Einstellungen: mit Backend liegen sie dort, nicht in settings.json
        ToolRegistry r = registry.getIfAvailable();
        Map<String, String> v = r != null ? r.settings(MemoriesModule.ID).values()
                : store.module(MemoriesModule.ID).map(ModuleSettings::values).orElse(Map.of());
        String storage = v.getOrDefault(MemoriesModule.STORAGE, MemoriesModule.STORAGE_DATABASE);
        if (!MemoriesModule.STORAGE_DIRECTORY.equals(storage) && !MemoriesModule.STORAGE_GIT.equals(storage)) {
            return database;
        }
        String dir = v.get(MemoriesModule.STORAGE_DIR);
        Key k = new Key(storage, dir == null || dir.isBlank() ? store.dir().resolve("memories") : Path.of(dir.strip()),
                MemoriesModule.STORAGE_GIT.equals(storage) ? v.get(MemoriesModule.GIT_URL) : null);
        synchronized (this) {
            if (!k.equals(key)) {
                GitMemorySync git = MemoriesModule.STORAGE_GIT.equals(k.storage())
                        ? GitMemorySync.open(k.dir(), k.url()) : null;
                FileMemoryStore created = git == null
                        ? new FileMemoryStore(k.dir(), System.getProperty("user.name"), FileMemoryStore.NONE)
                        : new FileMemoryStore(k.dir(), git.user(), git);
                created.addChangeListener(this::changed);
                files = created;
                key = k;
            }
            return files;
        }
    }

    private void changed() {
        listeners.forEach(Runnable::run);
    }

    @Override
    public void addChangeListener(Runnable listener) {
        listeners.add(listener);
    }

    @Override
    public List<MemoryViews.Entry> overview(String query, String project, String skill, int limit) {
        return current().overview(query, project, skill, limit);
    }

    @Override
    public Optional<MemoryViews.Entry> details(long id) {
        return current().details(id);
    }

    @Override
    public int count() {
        return current().count();
    }

    @Override
    public Set<String> references() {
        return current().references();
    }

    @Override
    public List<MemoryViews.Entry> related(List<String> references, String skill, int limit) {
        return current().related(references, skill, limit);
    }

    @Override
    public String search(String query, String project, String skill, String tag, MemoryViews.Type type,
                         Integer days, Integer limit) {
        return current().search(query, project, skill, tag, type, days, limit);
    }

    @Override
    public String view(long id) {
        return current().view(id);
    }

    @Override
    public String save(String title, String content, MemoryViews.Type type, String project, String skill,
                       String reference, List<String> tags, int maxContentChars) {
        return current().save(title, content, type, project, skill, reference, tags, maxContentChars);
    }

    @Override
    public String update(long id, String title, String content, String append, MemoryViews.Type type,
                         String project, String skill, String reference, List<String> tags, boolean temporaryOnly,
                         int maxContentChars) {
        return current().update(id, title, content, append, type, project, skill, reference, tags, temporaryOnly,
                maxContentChars);
    }

    @Override
    public String delete(long id, boolean temporaryOnly) {
        return current().delete(id, temporaryOnly);
    }

    @Override
    public String attachFile(long id, String filePath, Path source, String mediaType, boolean temporaryOnly) {
        return current().attachFile(id, filePath, source, mediaType, temporaryOnly);
    }

    @Override
    public String removeFile(long id, String filePath, boolean temporaryOnly) {
        return current().removeFile(id, filePath, temporaryOnly);
    }

    @Override
    public Optional<MemoryViews.File> file(long id, String filePath) {
        return current().file(id, filePath);
    }

    @Override
    public String viewFile(long id, String filePath) {
        return current().viewFile(id, filePath);
    }

    @Override
    public String exportFile(long id, String filePath, Path target) {
        return current().exportFile(id, filePath, target);
    }

    @Override
    public String share(long id, ShareViews.Request request, boolean revoke) {
        return current().share(id, request, revoke);
    }

    @Override
    public List<ShareViews.Share> shares(long id) {
        return current().shares(id);
    }

    @Override
    public String history(long id, Integer limit) {
        return current().history(id, limit);
    }

    @Override
    public List<ShareViews.Candidate> shareTargets() {
        return current().shareTargets();
    }
}
