package systems.grebe.devtools.mcp.modules.graph;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;

import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Edge;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Node;

/**
 * Gespeicherter Graph seitenweise gelesen ({@link GraphReader#nodesAfter}) – für {@link GraphDelta#between}, ohne den
 * alten Stand ganz in den Speicher zu holen. Kommt eine Seite nicht in {@link GraphDelta#NODE_ORDER}, bricht das Lesen
 * mit {@link IllegalStateException} ab (dann ganz neu schreiben statt ein falsches Delta).
 */
final class StoredPages {

    static final int PAGE = 5_000;

    private StoredPages() {
    }

    /** Kann die Ablage seitenweise lesen? */
    static boolean supported(GraphReader r) {
        return r.generation() != null && r.nodesAfter(null, 1) != null;
    }

    /** Alle Knoten in {@link GraphDelta#NODE_ORDER}. */
    static Iterator<Node> nodes(GraphReader r) {
        return pages(r, page -> page);
    }

    /** Alle Kanten in {@link GraphDelta#EDGE_ORDER}: je Seite Knoten deren ausgehende Kanten. */
    static Iterator<Edge> edges(GraphReader r) {
        return pages(r, page -> GraphDelta.sorted(r.edges(page.stream().map(Node::id).toList(),
                GraphReader.Direction.OUT, null), GraphDelta.EDGE_ORDER));
    }

    private static <T> Iterator<T> pages(GraphReader r, Function<List<Node>, List<T>> perPage) {
        return new Iterator<>() {
            private String after;
            private boolean done;
            private Iterator<T> current = Collections.emptyIterator();

            @Override
            public boolean hasNext() {
                while (!current.hasNext() && !done) {
                    List<Node> page = r.nodesAfter(after, PAGE);
                    if (page == null) {
                        throw new IllegalStateException("Ablage kann nicht seitenweise lesen");
                    }
                    for (Node n : page) {
                        if (after != null && n.id().compareTo(after) <= 0) {
                            throw new IllegalStateException("Knoten nicht nach ID sortiert: " + n.id());
                        }
                        after = n.id();
                    }
                    done = page.size() < PAGE;
                    current = perPage.apply(page).iterator();
                }
                return current.hasNext();
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                return current.next();
            }
        };
    }
}
