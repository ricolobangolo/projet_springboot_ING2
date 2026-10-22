package com.ing2.dining.graph.partition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.ing2.dining.common.graph.Edge;
import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.Partition;
import com.ing2.dining.common.graph.PartitioningStrategy;

class GraphPartitionerTest {

    private final GraphPartitioner partitioner = new GraphPartitioner();

    private static GraphPayload sampleGraph() {
        List<String> nodes = IntStream.range(0, 10).mapToObj(i -> "n" + i).toList();
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            edges.add(new Edge("n" + i, "n" + (i + 1)));
        }
        edges.add(new Edge("n9", "n0"));
        edges.add(new Edge("n0", "n5"));
        edges.add(new Edge("n5", "n0"));
        edges.add(new Edge("n2", "n8"));
        return new GraphPayload(nodes, edges);
    }

    @ParameterizedTest
    @EnumSource(PartitioningStrategy.class)
    @DisplayName("toute strategie couvre chaque noeud exactement une fois")
    void coversAllNodesExactlyOnce(PartitioningStrategy strategy) {
        GraphPayload graph = sampleGraph();
        List<Partition> partitions = partitioner.partition(graph, 3, strategy);

        assertThat(partitions).hasSize(3);

        Set<String> union = new LinkedHashSet<>();
        int total = 0;
        for (Partition partition : partitions) {
            assertThat(partition.adjacency().keySet())
                    .containsExactlyInAnyOrderElementsOf(partition.nodes());
            total += partition.size();
            for (String node : partition.nodes()) {
                assertThat(union.add(node))
                        .as("noeud %s present dans plusieurs partitions", node)
                        .isTrue();
            }
        }

        assertThat(total).isEqualTo(graph.nodeCount());
        assertThat(union).containsExactlyInAnyOrderElementsOf(graph.allNodes());
    }

    @ParameterizedTest
    @EnumSource(PartitioningStrategy.class)
    @DisplayName("le degre fusionne est exact, sans double comptage des arcs inter-partitions")
    void mergedDegreeIsExact(PartitioningStrategy strategy) {
        GraphPayload graph = sampleGraph();
        List<Partition> partitions = partitioner.partition(graph, 3, strategy);

        Map<String, Integer> merged = new TreeMap<>();
        for (Partition partition : partitions) {
            partition.adjacency().forEach((node, successors) -> merged.put(node, successors.size()));
        }

        Map<String, Integer> reference = new TreeMap<>();
        graph.adjacency().forEach((node, successors) -> reference.put(node, successors.size()));

        assertThat(merged).isEqualTo(reference);
    }

    @Test
    @DisplayName("le partitionnement RANGE produit des tranches contigues equilibrees")
    void rangeIsBalanced() {
        List<Partition> partitions = partitioner.partition(sampleGraph(), 3, PartitioningStrategy.RANGE);

        assertThat(partitions.get(0).nodes()).containsExactly("n0", "n1", "n2", "n3");
        assertThat(partitions.get(1).nodes()).containsExactly("n4", "n5", "n6");
        assertThat(partitions.get(2).nodes()).containsExactly("n7", "n8", "n9");
    }

    @Test
    @DisplayName("le partitionnement ROUND_ROBIN garantit un ecart d'au plus un noeud")
    void roundRobinIsBalanced() {
        List<Partition> partitions = partitioner.partition(sampleGraph(), 3, PartitioningStrategy.ROUND_ROBIN);
        int min = partitions.stream().mapToInt(Partition::size).min().orElseThrow();
        int max = partitions.stream().mapToInt(Partition::size).max().orElseThrow();

        assertThat(max - min).isLessThanOrEqualTo(1);
        assertThat(partitions.get(0).nodes()).containsExactly("n0", "n3", "n6", "n9");
    }

    @Test
    @DisplayName("les arcs inter-partitions sont comptes une seule fois")
    void countsCrossPartitionEdges() {
        GraphPayload graph = sampleGraph();
        List<Partition> partitions = partitioner.partition(graph, 3, PartitioningStrategy.RANGE);

        Map<String, Integer> nodePartition = partitioner.nodeToPartition(partitions);
        int expected = 0;
        for (Map.Entry<String, List<String>> entry : graph.adjacency().entrySet()) {
            for (String successor : entry.getValue()) {
                if (!nodePartition.get(entry.getKey()).equals(nodePartition.get(successor))) {
                    expected++;
                }
            }
        }

        assertThat(partitioner.crossPartitionEdges(graph, partitions)).isEqualTo(expected);
    }

    @Test
    @DisplayName("un graphe vide ne produit aucune partition")
    void emptyGraph() {
        assertThat(partitioner.partition(new GraphPayload(List.of(), List.of()), 3,
                PartitioningStrategy.RANGE)).isEmpty();
    }

    @Test
    @DisplayName("le nombre de partitions est borne par le nombre de noeuds")
    void partitionsBoundedByNodeCount() {
        GraphPayload graph = new GraphPayload(List.of("a", "b"), List.of(new Edge("a", "b")));
        assertThat(partitioner.partition(graph, 10, PartitioningStrategy.HASH)).hasSize(2);
    }
}
