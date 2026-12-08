package systems.grebe.devtools.mcp;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.application.Application;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationExcludeFilter;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import systems.grebe.devtools.mcp.channel.ChannelBridge;
import systems.grebe.devtools.mcp.config.ModuleSettings;
import systems.grebe.devtools.mcp.config.SettingsStore;
import systems.grebe.devtools.mcp.discovery.BackendDiscovery;
import systems.grebe.devtools.mcp.fx.FxApp;
import systems.grebe.devtools.mcp.modules.skills.SkillsModule;
import systems.grebe.devtools.mcp.plugin.PluginSigner;
import systems.grebe.devtools.mcp.remote.EmbeddedAccounts;
import systems.grebe.devtools.mcp.remote.EmbeddedBackend;

/**
 * Einstiegspunkt. Die Klasse erweitert bewusst NICHT {@link Application}, damit die App auch
 * aus einem Fat-Jar (JavaFX auf dem Classpath) startet.
 *
 * <p>Mit {@code --headless} (oder {@code DEVTOOLS_MCP_HEADLESS=true}) startet nur der MCP-Server, ohne
 * JavaFX-Fenster und Tray. Angemeldet wird dann über {@code DEVTOOLS_MCP_TOKEN} (persönliches Desktop-Token) oder
 * {@code DEVTOOLS_MCP_USER}/{@code DEVTOOLS_MCP_PASSWORD}; mit Fenster fragt die App beim Start.
 *
 * <p>{@code stdio} startet statt der App einen stdio-Proxy zur laufenden App (für Claude Code: Tools und Channel in
 * einem Eintrag), {@code channel} nur die Channel-Benachrichtigungen ({@link ChannelBridge}); {@code sign-plugin}
 * signiert ein Plugin ({@link PluginSigner}).
 *
 * <p>Das Backend (Paket {@code systems.grebe.devtools.mcp.backend}) nimmt nicht der Component-Scan auf, sondern
 * {@link EmbeddedBackend} – nur ohne eingetragenen Team-Server.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(excludeFilters = {
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = AutoConfigurationExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.REGEX, pattern = "systems\\.grebe\\.devtools\\.mcp\\.backend\\..*")})
public class DevToolsMcpApplication {

    public static final String HEADLESS_ARG = "--headless";

    /** Ohne eingebettetes Backend unnötig: Datenbanken, JPA, Flyway und der GraphQL-Server. */
    static final List<String> BACKEND_AUTO_CONFIG = List.of(
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
            "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
            "org.springframework.boot.graphql.autoconfigure.GraphQlAutoConfiguration",
            "org.springframework.boot.graphql.autoconfigure.servlet.GraphQlWebMvcAutoConfiguration");

    /**
     * JavaFX warnt beim Start, wenn es vom Classpath statt als Modul geladen wird – im Fat-Jar geht es nicht anders.
     * Fest referenziert, weil java.util.logging Logger nur schwach hält (sonst ginge der Level wieder verloren).
     */
    private static final Logger FX_PLATFORM_LOG = Logger.getLogger("com.sun.javafx.application.PlatformImpl");

    /** Seitencache der eingebetteten ArcadeDB in MB. */
    static final String ARCADEDB_PAGE_RAM = "arcadedb.maxPageRAM";

    /** Heap-Grenze, wenn beim Start keine angegeben ist – ohne nimmt sich die JVM ¼ des RAMs. */
    static final String MAX_HEAP = "-Xmx640m";

    public static void main(String[] args) {
        if (args.length > 0 && PluginSigner.COMMAND.equals(args[0])) {
            PluginSigner.main(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args.length > 0 && (ChannelBridge.STDIO_COMMAND.equals(args[0]) || ChannelBridge.COMMAND.equals(args[0]))) {
            ChannelBridge.main(args);
            return;
        }
        relaunchWithHeapLimit(args);
        // ArcadeDB (Code-Graph) hält sonst ¼ des Heaps als Seitencache, bei 6 GB Heap 1,5 GB; der Rest kommt aus dem OS-Cache
        if (System.getProperty(ARCADEDB_PAGE_RAM) == null) {
            System.setProperty(ARCADEDB_PAGE_RAM, "128");
        }
        if (headless(args)) {
            startSpring(args, true);
        } else {
            FX_PLATFORM_LOG.setLevel(Level.SEVERE);
            Application.launch(FxApp.class, args);
        }
    }

    /**
     * Per {@code java -jar} ohne eigene Heap-Grenze gestartet: einmal mit {@link #MAX_HEAP} neu starten und mit dessen
     * Exit-Code enden. Klappt der Start nicht, läuft die App ohne Grenze weiter.
     */
    private static void relaunchWithHeapLimit(String[] args) {
        List<String> cmd = heapLimitCommand(ProcessHandle.current().info().command().orElse(null),
                System.getProperty("java.class.path"), ManagementFactory.getRuntimeMXBean().getInputArguments(), args);
        if (cmd == null) {
            return;
        }
        Process child;
        try {
            child = new ProcessBuilder(cmd).inheritIO().start();
        } catch (IOException e) {
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(child::destroy)); // beendet man diesen Prozess, auch die App
        try {
            System.exit(child.waitFor());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.exit(1);
        }
    }

    /**
     * Befehl für den Neustart mit {@link #MAX_HEAP}, oder {@code null}: nicht aus einem Jar gestartet (IDE, Tests),
     * Heap-Grenze schon angegeben oder Debugger angehängt (sein Port ist belegt).
     */
    static List<String> heapLimitCommand(String java, String classPath, List<String> jvmArgs, String[] args) {
        boolean jar = classPath != null && classPath.endsWith(".jar") && !classPath.contains(File.pathSeparator);
        if (java == null || !jar || jvmArgs.stream().anyMatch(a -> a.startsWith("-Xmx") || a.startsWith("-XX:MaxHeapSize")
                || a.startsWith("-XX:MaxRAM") || a.startsWith("-agentlib:jdwp"))) {
            return null;
        }
        List<String> cmd = new ArrayList<>(List.of(java, MAX_HEAP));
        cmd.addAll(jvmArgs);
        cmd.add("-jar");
        cmd.add(classPath);
        cmd.addAll(Arrays.asList(args));
        return cmd;
    }

    static boolean headless(String[] args) {
        return Arrays.asList(args).contains(HEADLESS_ARG)
                || Boolean.parseBoolean(System.getenv("DEVTOOLS_MCP_HEADLESS"));
    }

    /** Start aus der Desktop-App (JavaFX, Tray). */
    public static ConfigurableApplicationContext startSpring(String[] args) {
        return startSpring(args, false);
    }

    /**
     * Startet den Spring-Kontext (inkl. MCP-Server). Die Einstellungen werden vorab geladen, weil der
     * HTTP-Port vor dem Start des Webservers feststehen muss und davon abhängt, ob das Backend eingebettet läuft.
     */
    static ConfigurableApplicationContext startSpring(String[] args, boolean headless) {
        SettingsStore store = new SettingsStore(SettingsStore.defaultHome());
        String[] springArgs = Arrays.stream(args).filter(a -> !HEADLESS_ARG.equals(a)).toArray(String[]::new);
        return new SpringApplicationBuilder(DevToolsMcpApplication.class)
                .headless(headless) // ohne headless: AWT-SystemTray
                .properties(properties(store, headless, System.getenv()))
                .initializers(ctx -> ctx.getBeanFactory().registerSingleton("settingsStore", store))
                .run(springArgs);
    }

    /**
     * Port, eingebettetes Backend ja/nein, ohne Fenster die Anmeldung aus der Umgebung und – falls früher eingestellt –
     * die Verbindung der Skill-Datenbank.
     */
    static Map<String, Object> properties(SettingsStore store, boolean headless, Map<String, String> environment) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("server.port", store.server().port());
        p.put("devtools.headless", headless);
        if (headless) {
            putIfSet(p, "devtools.login.token", environment.get("DEVTOOLS_MCP_TOKEN"));
            putIfSet(p, "devtools.login.username", environment.get("DEVTOOLS_MCP_USER"));
            putIfSet(p, "devtools.login.password", environment.get("DEVTOOLS_MCP_PASSWORD"));
        }
        boolean embedded = !store.team().configured();
        p.put(EmbeddedBackend.PROPERTY, embedded);
        if (!embedded) {
            p.put("spring.autoconfigure.exclude", String.join(",", BACKEND_AUTO_CONFIG));
            return p;
        }
        if (store.team().advertise()) {
            // Advertise-Endpunkt: Backend im lokalen Netzwerk erreichbar; alles außer GraphQL und Blobs bleibt lokal
            // (LocalOnlyFilter)
            p.put("server.address", "0.0.0.0");
            p.put("devtools.discovery.advertise", true);
            p.put("devtools.discovery.kind", BackendDiscovery.KIND_DESKTOP);
        }
        Map<String, String> skills = store.module(SkillsModule.ID).map(ModuleSettings::values).orElse(Map.of());
        putIfSet(p, "devtools.skills.datasource.url", skills.get(SkillsModule.LEGACY_JDBC_URL));
        putIfSet(p, "devtools.skills.datasource.username", skills.get(SkillsModule.LEGACY_USERNAME));
        putIfSet(p, "devtools.skills.datasource.password", skills.get(SkillsModule.LEGACY_PASSWORD));
        EmbeddedAccounts.email(store).ifPresent(o -> p.put("devtools.skills.legacy-owner", o.toLowerCase(java.util.Locale.ROOT)));
        return p;
    }

    private static void putIfSet(Map<String, Object> p, String key, String value) {
        if (value != null && !value.isBlank()) {
            p.put(key, value);
        }
    }
}
