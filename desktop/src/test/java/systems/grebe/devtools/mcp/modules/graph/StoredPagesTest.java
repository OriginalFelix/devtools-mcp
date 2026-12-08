package systems.grebe.devtools.mcp.modules.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Confidence;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Edge;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.GraphFile;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Kind;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Node;
import systems.grebe.devtools.mcp.modules.graph.CodeGraph.Relation;

class StoredPagesTest {

    private static Node node(int i) {
        return new Node(String.format("n%06d", i), Kind.METHOD, "m" + i, null, null, null, null, null, null, null);
    }

    private static Edge edge(int from, int to) {
        return new Edge(node(from).id(), node(to).id(), Relation.CALLS, Confidence.EXTRACTED, null, null, null);
    }

    /** Leser über einer sortierten Knotenliste, mit den Seiten wie die Datenbank. */
    private static GraphReader reader(List<Node> nodes, List<Edge> edges) {
        TreeMap<String, Node> byId = new TreeMap<>();
        nodes.forEach(n -> byId.put(n.id(), n));
        return (GraphReader) Proxy.newProxyInstance(GraphReader.class.getClassLoader(),
                new Class<?>[] {GraphReader.class}, (p, m, a) -> switch (m.getName()) {
                    case "generation" -> "g1";
                    case "nodesAfter" -> {
                        Map<String, Node> tail = a[0] == null ? byId : byId.tailMap((String) a[0], false);
                        yield new ArrayList<>(tail.values()).subList(0, Math.min((int) a[1], tail.size()));
                    }
                    case "edges" -> {
                        Collection<?> ids = (Collection<?>) a[0];
                        yield edges.stream().filter(e -> ids.contains(e.from())).toList();
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    @Test
    void deltaOverSeveralPagesMatchesTheInMemoryDelta() {
        int n = StoredPages.PAGE * 2 + 17;
        List<Node> oldNodes = new ArrayList<>();
        List<Edge> oldEdges = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            oldNodes.add(node(i));
            oldEdges.add(edge(i, (i * 7) % n));
        }
        List<Node> nextNodes = new ArrayList<>(oldNodes);
        List<Edge> nextEdges = new ArrayList<>(oldEdges);
        nextNodes.remove(StoredPages.PAGE); // an der Seitengrenze entfernt
        nextNodes.add(node(n + 1));
        nextEdges.removeIf(e -> e.from().equals(node(StoredPages.PAGE).id()) || e.to().equals(node(StoredPages.PAGE).id()));
        nextEdges.add(edge(n + 1, 3));
        Collections.shuffle(oldEdges);
        GraphFile old = graph(oldNodes, oldEdges);
        GraphFile next = graph(nextNodes, nextEdges);

        GraphReader stored = reader(GraphDelta.sorted(oldNodes, GraphDelta.NODE_ORDER), oldEdges);
        assertThat(StoredPages.supported(stored)).isTrue();
        GraphDelta paged = GraphDelta.between(Map.of(), StoredPages.nodes(stored), StoredPages.edges(stored), next,
                GraphDelta.sorted(nextNodes, GraphDelta.NODE_ORDER), GraphDelta.sorted(nextEdges, GraphDelta.EDGE_ORDER));
        GraphDelta inMemory = GraphDelta.between(old, next);

        assertThat(paged.removedNodes()).containsExactly(node(StoredPages.PAGE).id());
        assertThat(paged.addedNodes()).containsExactly(node(n + 1));
        assertThat(paged.addedEdges()).containsExactly(edge(n + 1, 3));
        assertThat(paged.removedEdges()).containsExactlyInAnyOrderElementsOf(inMemory.removedEdges()).isNotEmpty();
        assertThat(paged.changedNodes()).isEmpty();
        assertThat(paged.changedEdges()).isEmpty();
    }

    @Test
    void unsortedPagesAbortInsteadOfAWrongDelta() {
        List<Node> shuffled = new ArrayList<>(List.of(node(2), node(1)));
        GraphReader stored = (GraphReader) Proxy.newProxyInstance(GraphReader.class.getClassLoader(),
                new Class<?>[] {GraphReader.class}, (p, m, a) -> a[0] == null ? shuffled : List.of());
        assertThatThrownBy(() -> StoredPages.nodes(stored).forEachRemaining(x -> { }))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("sortiert");
    }

    private static GraphFile graph(List<Node> nodes, List<Edge> edges) {
        return new GraphFile("f", 1, "p", "/", null, null, null, "gen", Map.of(), List.of(), List.of(), nodes, edges);
    }
}
