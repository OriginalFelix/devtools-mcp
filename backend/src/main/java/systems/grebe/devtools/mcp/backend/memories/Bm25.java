package systems.grebe.devtools.mcp.backend.memories;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * BM25-Ranking für die Memory-Suche (Retrieval der Abschnitte für memories_search). Ein Begriff trifft jedes Wort, das
 * ihn enthält – wie die Datenbanksuche per {@code LIKE}, damit auch Teile deutscher Komposita zählen ({@code heap} in
 * {@code Heapdump}).
 */
final class Bm25 {

    private static final double K1 = 1.2;
    private static final double B = 0.75;
    /** Zielgröße eines Abschnitts angehängter Dateien in Zeichen. */
    static final int CHUNK = 600;

    private Bm25() {
    }

    /** Wörter in Kleinschreibung (Buchstaben, Ziffern, {@code -} und {@code _} bleiben im Wort). */
    static List<String> tokens(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}_-]+"))
                .filter(t -> !t.isEmpty()).toList();
    }

    /**
     * Zerlegt Text in Abschnitte von etwa {@value #CHUNK} Zeichen: an Leerzeilen, sonst an Zeilenenden, notfalls hart.
     */
    static List<String> chunks(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        StringBuilder cur = new StringBuilder();
        for (String line : text.strip().split("\\R")) {
            if (line.isBlank() && cur.length() >= CHUNK / 2) {
                flush(cur, out);
                continue;
            }
            for (String piece : hardSplit(line)) {
                if (cur.length() + piece.length() > CHUNK) {
                    flush(cur, out);
                }
                cur.append(piece).append('\n');
            }
        }
        flush(cur, out);
        return out;
    }

    private static List<String> hardSplit(String line) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < line.length(); i += CHUNK) {
            parts.add(line.substring(i, Math.min(line.length(), i + CHUNK)));
        }
        return parts.isEmpty() ? List.of("") : parts;
    }

    private static void flush(StringBuilder cur, List<String> out) {
        String s = cur.toString().strip();
        if (!s.isEmpty()) {
            out.add(s);
        }
        cur.setLength(0);
    }

    /** BM25-Gewicht je Dokument (Wortlisten aus {@link #tokens}); IDF über genau diese Dokumente. */
    static double[] scores(List<List<String>> docs, List<String> terms) {
        double[] scores = new double[docs.size()];
        if (docs.isEmpty() || terms.isEmpty()) {
            return scores;
        }
        double avg = Math.max(1, docs.stream().mapToInt(List::size).average().orElse(1));
        for (String raw : terms) {
            String term = raw.replaceAll("[^\\p{L}\\p{N}_-]+", ""); // wie tokens(), z.B. '#77' -> '77'
            if (term.isEmpty()) {
                continue;
            }
            int[] tf = new int[docs.size()];
            int df = 0;
            for (int i = 0; i < docs.size(); i++) {
                for (String token : docs.get(i)) {
                    if (token.contains(term)) {
                        tf[i]++;
                    }
                }
                if (tf[i] > 0) {
                    df++;
                }
            }
            double idf = Math.log(1 + (docs.size() - df + 0.5) / (df + 0.5));
            for (int i = 0; i < docs.size(); i++) {
                if (tf[i] > 0) {
                    double norm = K1 * (1 - B + B * docs.get(i).size() / avg);
                    scores[i] += idf * tf[i] * (K1 + 1) / (tf[i] + norm);
                }
            }
        }
        return scores;
    }
}
