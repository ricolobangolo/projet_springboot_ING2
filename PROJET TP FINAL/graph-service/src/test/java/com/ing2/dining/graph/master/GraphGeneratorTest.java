package com.ing2.dining.graph.master;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.graph.web.dto.GraphGenerationRequest;

class GraphGeneratorTest {

    private final GraphGenerator generator = new GraphGenerator();

    @Test
    @DisplayName("la generation est deterministe pour une graine donnee")
    void deterministic() {
        GraphPayload first = generator.generate(100, 4, 42);
        GraphPayload second = generator.generate(100, 4, 42);

        assertThat(second).isEqualTo(first);
        assertThat(first.nodeCount()).isEqualTo(100);
    }

    @Test
    @DisplayName("une graine differente produit un graphe different")
    void seedChangesGraph() {
        assertThat(generator.generate(100, 4, 1))
                .isNotEqualTo(generator.generate(100, 4, 2));
    }

    @Test
    @DisplayName("le graphe contient une chaine garantissant l'accessibilite")
    void containsConnectingChain() {
        GraphPayload graph = generator.generate(50, 3, 7);
        Set<String> edges = new HashSet<>();
        graph.edges().forEach(edge -> edges.add(edge.from() + "->" + edge.to()));

        for (int i = 0; i < 49; i++) {
            assertThat(edges).contains("n" + i + "->n" + (i + 1));
        }
    }

    @Test
    @DisplayName("les arcs sont uniques et referencent des noeuds connus")
    void edgesAreUniqueAndValid() {
        GraphPayload graph = generator.generate(80, 3, 9);

        Set<String> keys = new HashSet<>();
        graph.edges().forEach(edge -> {
            assertThat(keys.add(edge.from() + "->" + edge.to())).isTrue();
            assertThat(graph.nodes()).contains(edge.from(), edge.to());
        });
    }

    @Test
    @DisplayName("un graphe sans arcs aleatoires reste une chaine")
    void zeroAverageDegreeGivesChain() {
        GraphPayload graph = generator.generate(10, 0, 5);

        assertThat(graph.edgeCount()).isEqualTo(9);
    }

    @Test
    @DisplayName("les parametres par defaut et la limite de taille sont appliques")
    void defaults() {
        GraphPayload graph = generator.generate(new GraphGenerationRequest(null, null, null));

        assertThat(graph.nodeCount()).isEqualTo(1_000);
        assertThat(generator.generate(200_000, 64, 42).edgeCount()).isLessThanOrEqualTo(250_000);
    }
}
