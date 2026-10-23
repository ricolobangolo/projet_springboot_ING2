package com.ing2.dining.common.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GraphPayloadTest {

    @Test
    @DisplayName("l'adjacence est construite sans doublon et inclut les noeuds isoles")
    void buildsAdjacency() {
        GraphPayload graph = new GraphPayload(
                List.of("A", "B", "C", "D"),
                List.of(new Edge("A", "B"), new Edge("A", "B"), new Edge("A", "C")));

        Map<String, List<String>> adjacency = graph.adjacency();

        assertThat(adjacency).containsOnlyKeys("A", "B", "C", "D");
        assertThat(adjacency.get("A")).containsExactly("B", "C");
        assertThat(adjacency.get("D")).isEmpty();
    }

    @Test
    @DisplayName("les noeuds presents uniquement dans les arcs sont pris en compte")
    void nodesFromEdgesAreIncluded() {
        GraphPayload graph = new GraphPayload(List.of(), List.of(new Edge("X", "Y")));

        assertThat(graph.allNodes()).containsExactlyInAnyOrder("X", "Y");
        assertThat(graph.nodeCount()).isEqualTo(2);
        assertThat(graph.edgeCount()).isEqualTo(1);
    }
}
