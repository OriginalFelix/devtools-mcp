package systems.grebe.devtools.mcp.modules.rewrite;

import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.openrewrite.Recipe;
import org.openrewrite.config.CompositeRecipe;
import org.openrewrite.java.OrderImports;
import org.openrewrite.java.RemoveUnusedImports;
import org.openrewrite.java.format.AutoFormat;
import org.openrewrite.java.format.BlankLines;
import org.openrewrite.java.format.EmptyNewlineAtEndOfFile;
import org.openrewrite.java.format.NormalizeTabsOrSpaces;
import org.openrewrite.java.format.RemoveTrailingWhitespace;
import org.openrewrite.java.format.Spaces;
import org.openrewrite.java.format.TabsAndIndents;
import org.openrewrite.java.format.WrappingAndBraces;
import systems.grebe.devtools.mcp.core.ConfigGroup;

/**
 * Wählbare OpenRewrite-Regeln. {@link #before}/{@link #after} sind das Beispiel, das die App beim Auswählen zeigt –
 * {@code RewriteRuleTest} prüft, dass das Rezept aus {@code before} genau {@code after} macht.
 */
enum RewriteRule {

    REMOVE_UNUSED_IMPORTS("removeUnusedImports", "Unbenutzte Imports entfernen", true, RemoveUnusedImports::new, """
            import java.util.List;
            import java.util.Map;

            class Example {
                List<String> names;
            }
            """, """
            import java.util.List;

            class Example {
                List<String> names;
            }
            """),
    ORDER_IMPORTS("orderImports", "Imports sortieren", false, () -> new OrderImports(false, null), """
            import java.util.Map;
            import java.io.File;
            import java.util.List;

            class Example {
                Map<String, List<File>> files;
            }
            """, """
            import java.io.File;
            import java.util.List;
            import java.util.Map;

            class Example {
                Map<String, List<File>> files;
            }
            """),
    REMOVE_TRAILING_WHITESPACE("removeTrailingWhitespace", "Leerzeichen am Zeilenende entfernen", true,
            RemoveTrailingWhitespace::new, "class Example {   \n    int count;  \n}\n", "class Example {\n    int count;\n}\n"),
    EMPTY_NEWLINE_AT_EOF("emptyNewlineAtEndOfFile", "Zeilenumbruch am Dateiende", true, EmptyNewlineAtEndOfFile::new,
            "class Example {\n}", "class Example {\n}\n"),
    NORMALIZE_TABS("normalizeTabsOrSpaces", "Tabs/Leerzeichen vereinheitlichen", false, NormalizeTabsOrSpaces::new,
            "class Example {\n\tint a;\n    int b;\n}\n", "class Example {\n    int a;\n    int b;\n}\n"),
    TABS_AND_INDENTS("tabsAndIndents", "Einrückung", false, TabsAndIndents::new, """
            class Example {
              void run() {
                      if (ready()) {
              start();
                      }
              }
            }
            """, """
            class Example {
                void run() {
                    if (ready()) {
                        start();
                    }
                }
            }
            """),
    SPACES("spaces", "Leerzeichen um Operatoren und Klammern", false, Spaces::new, """
            class Example {
                int max(int a,int b){
                    if(a>b){
                        return a;
                    }
                    return b;
                }
            }
            """, """
            class Example {
                int max(int a, int b) {
                    if (a > b) {
                        return a;
                    }
                    return b;
                }
            }
            """),
    BLANK_LINES("blankLines", "Leerzeilen", false, BlankLines::new, """
            class Example {
                int count;



                void start() {
                }
                void stop() {
                }
            }
            """, """
            class Example {
                int count;


                void start() {
                }

                void stop() {
                }
            }
            """),
    // allein lässt WrappingAndBraces umbrochene Zeilen uneingerückt – AutoFormat rückt danach auch ein
    WRAPPING_AND_BRACES("wrappingAndBraces", "Umbrüche und Klammern", false,
            () -> new CompositeRecipe(List.of(new WrappingAndBraces(), new TabsAndIndents())), """
            class Example {
                @Override public String toString() {
                    return "Example";
                }
            }
            """, """
            class Example {
                @Override
                public String toString() {
                    return "Example";
                }
            }
            """),
    AUTO_FORMAT("autoFormat", "Komplett formatieren (alle Formatregeln)", false, () -> new AutoFormat(null), """
            class Example{
              int max(int a,int b){
                if(a>b) return a;
                return b;}
            }
            """, """
            class Example {
                int max(int a, int b) {
                    if (a > b) return a;
                    return b;
                }
            }
            """);

    private static final Pattern TRAILING = Pattern.compile("(?m) +$");

    final String id;
    final String label;
    final boolean enabledByDefault;
    final Supplier<Recipe> recipe;
    final String before;
    final String after;

    RewriteRule(String id, String label, boolean enabledByDefault, Supplier<Recipe> recipe, String before, String after) {
        this.id = id;
        this.label = label;
        this.enabledByDefault = enabledByDefault;
        this.recipe = recipe;
        this.before = before;
        this.after = after;
    }

    ConfigGroup group() {
        return new ConfigGroup(id, label, "Vorher:\n" + visible(before) + "\n\nNachher:\n" + visible(after));
    }

    /** Macht Unsichtbares im Beispiel sichtbar: Tabs, Leerzeichen am Zeilenende, fehlender Umbruch am Dateiende. */
    static String visible(String code) {
        String s = TRAILING.matcher(code.replace("\t", "→   ")).replaceAll(m -> "·".repeat(m.end() - m.start()));
        return code.endsWith("\n") ? s.stripTrailing() : s + "   ⟵ kein Zeilenumbruch am Dateiende";
    }
}
