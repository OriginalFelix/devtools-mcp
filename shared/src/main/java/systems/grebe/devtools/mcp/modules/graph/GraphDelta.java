package systems.grebe.devtools.mcp.modules.graph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Community;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Edge;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.FileEntry;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.GraphFile;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Node;

/**
 * Unterschied zwischen zwei Ständen eines Code-Graphen – für das inkrementelle Speichern nach einem Commit: statt den
 * ganzen Graphen neu zu schreiben, wendet die Ablage nur diese Änderungen auf den gespeicherten Stand an
 * ({@link GraphProvider#update}). Kanten sind über (von, nach, Relation) identifiziert, Knoten über ihre ID.
 *
 * <p>Ein Knoten, dessen Art sich geändert hat (z.B. Klasse → Interface), steht unter {@code removedNodes} und
 * {@code addedNodes}; seine Kanten stehen dann vollständig unter {@code addedEdges}, weil das Entfernen sie mitnimmt.
 *
 * @param files        neue oder geänderte Quelldateien
 * @param changedNodes vorhandene Knoten mit geänderten Eigenschaften (gleiche Art)
 * @param changedEdges vorhandene Kanten mit geänderten Eigenschaften (Sicherheit, Score, Anzahl, Zeile)
 * @param header       Kopfdaten des neuen Stands (Commit, Statistik, Communities …) ohne Knoten und Kanten
 */
public record GraphDelta(List<FileEntry> files, List<String> removedFiles, List<Node> addedNodes,
                         List<Node> changedNodes, List<String> removedNodes, List<Edge> addedEdges,
                         List<Edge> changedEdges, List<Edge> removedEdges, Header header) {

    /** Kopfdaten des neuen Stands. */
    public record Header(String commit, String builtAt, String generator, int version, long files, long nodes,
                         long edges, Map<String, Object> stats, List<Community> communities) {

        static Header of(GraphFile g) {
            return new Header(g.commit(), g.builtAt(), g.generator(), g.version(), g.files().size(), g.nodes().size(),
                    g.edges().size(), g.stats(), g.communities() == null ? List.of() : g.communities());
        }
    }

    /** Anzahl der Änderungen (Dateien, Knoten, Kanten). */
    public int size() {
        return files.size() + removedFiles.size() + addedNodes.size() + changedNodes.size() + removedNodes.size()
                + addedEdges.size() + changedEdges.size() + removedEdges.size();
    }

    /** Schlüssel einer Kante: von, nach, Relation. */
    public static String edgeKey(Edge e) {
        return e.from() + '\u0000' + e.to() + '\u0000' + e.rel().name();
    }

    /** Ordnung der Knoten für {@link #between(Map, Iterator, Iterator, GraphFile, List, List)}: nach ID. */
    public static final Comparator<Node> NODE_ORDER = Comparator.comparing(Node::id);

    /** Ordnung der Kanten: nach {@link #edgeKey} (von, nach, Relation). */
    public static final Comparator<Edge> EDGE_ORDER = Comparator.comparing(Edge::from).thenComparing(Edge::to)
            .thenComparing(e -> e.rel().name());

    /** Änderungen von {@code old} nach {@code next}. */
    public static GraphDelta between(GraphFile old, GraphFile next) {
        Map<String, String> oldFiles = new HashMap<>();
        old.files().forEach(f -> oldFiles.put(f.path(), f.sha256()));
        return between(oldFiles, sorted(old.nodes(), NODE_ORDER).iterator(),
                sorted(old.edges(), EDGE_ORDER).iterator(), next, sorted(next.nodes(), NODE_ORDER),
                sorted(next.edges(), EDGE_ORDER));
    }

    public static <T> List<T> sorted(List<T> list, Comparator<? super T> order) {
        List<T> out = new ArrayList<>(list);
        out.sort(order);
        return out;
    }

    /**
     * Änderungen zum alten Stand, der nur gestreamt wird (seitenweise aus der Ablage) – im Speicher ist nur
     * {@code next}. Dateien vergleicht er über die Prüfsumme (Zeilen und Parse-Fehler folgen aus dem Inhalt).
     *
     * @param oldFiles  Pfad → SHA-256 des alten Stands
     * @param oldNodes  Knoten des alten Stands in {@link #NODE_ORDER}
     * @param oldEdges  Kanten des alten Stands in {@link #EDGE_ORDER}, erst nach den Knoten gelesen
     * @param nextNodes Knoten von {@code next} in {@link #NODE_ORDER}
     * @param nextEdges Kanten von {@code next} in {@link #EDGE_ORDER}
     */
    public static GraphDelta between(Map<String, String> oldFiles, Iterator<Node> oldNodes, Iterator<Edge> oldEdges,
                                     GraphFile next, List<Node> nextNodes, List<Edge> nextEdges) {
        List<FileEntry> files = new ArrayList<>();
        Set<String> nextFiles = new HashSet<>();
        for (FileEntry f : next.files()) {
            nextFiles.add(f.path());
            if (!f.sha256().equals(oldFiles.get(f.path()))) {
                files.add(f);
            }
        }
        List<String> removedFiles = oldFiles.keySet().stream().filter(p -> !nextFiles.contains(p)).sorted().toList();

        Set<String> recreated = new HashSet<>();
        List<Node> added = new ArrayList<>();
        List<Node> changed = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        Node o = oldNodes.hasNext() ? oldNodes.next() : null;
        int i = 0;
        while (o != null || i < nextNodes.size()) {
            Node n = i < nextNodes.size() ? nextNodes.get(i) : null;
            int c = o == null ? 1 : n == null ? -1 : NODE_ORDER.compare(o, n);
            if (c < 0) {
                removed.add(o.id());
            } else if (c > 0) {
                added.add(n);
            } else if (o.kind() != n.kind()) {
                removed.add(n.id());
                added.add(n);
                recreated.add(n.id());
            } else if (!o.equals(n)) {
                changed.add(n);
            }
            if (c <= 0) {
                o = oldNodes.hasNext() ? oldNodes.next() : null;
            }
            if (c >= 0) {
                i++;
            }
        }

        List<Edge> addedEdges = new ArrayList<>();
        List<Edge> changedEdges = new ArrayList<>();
        List<Edge> removedEdges = new ArrayList<>();
        Edge oe = oldEdges.hasNext() ? oldEdges.next() : null;
        i = 0;
        while (oe != null || i < nextEdges.size()) {
            Edge e = i < nextEdges.size() ? nextEdges.get(i) : null;
            int c = oe == null ? 1 : e == null ? -1 : EDGE_ORDER.compare(oe, e);
            if (c < 0) {
                removedEdges.add(oe);
            } else if (c > 0 || recreated.contains(e.from()) || recreated.contains(e.to())) {
                addedEdges.add(e); // neu – oder ein Ende wird neu angelegt, dann ist die Kante mit weg
            } else if (!Objects.equals(oe, e)) {
                changedEdges.add(e);
            }
            if (c <= 0) {
                oe = oldEdges.hasNext() ? oldEdges.next() : null;
            }
            if (c >= 0) {
                i++;
            }
        }
        return new GraphDelta(files, removedFiles, added, changed, removed, addedEdges, changedEdges, removedEdges,
                Header.of(next));
    }
}
