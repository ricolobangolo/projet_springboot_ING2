package com.ing2.dining.graph.partition;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.Partition;
import com.ing2.dining.common.graph.PartitioningStrategy;

/**
 * Decoupe un graphe en partitions equilibrees (section 5, point 2).
 *
 * <p>Trois strategies sont proposees :
 * <ul>
 *   <li>{@link PartitioningStrategy#RANGE} : intervalles contigus, simple et previsible ;</li>
 *   <li>{@link PartitioningStrategy#ROUND_ROBIN} : tourniquet, ecart d'au plus un noeud ;</li>
 *   <li>{@link PartitioningStrategy#HASH} : hachage du nom, repartition independante de
 *       l'ordre d'insertion.</li>
 * </ul>
 *
 * <p>Chaque Worker recoit uniquement les noeuds qui lui sont attribues et leur liste
 * de successeurs. Les arcs inter-partitions restent visibles dans la liste du noeud
 * source, mais le noeud cible n'est jamais recalcule ailleurs : le degre sortant est
 * donc compte exactement une fois (pas de double comptage).
 */
@Component
public class GraphPartitioner {

    public List<Partition> partition(GraphPayload graph, int requestedPartitions, PartitioningStrategy strategy) {
        List<String> nodes = new ArrayList<>(graph.allNodes());
        if (nodes.isEmpty()) {
            return List.of();
        }

        int count = Math.max(1, Math.min(requestedPartitions, nodes.size()));
        List<List<String>> buckets = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            buckets.add(new ArrayList<>());
        }

        PartitioningStrategy effective = strategy == null ? PartitioningStrategy.RANGE : strategy;
        for (int i = 0; i < nodes.size(); i++) {
            String node = nodes.get(i);
            int bucket = switch (effective) {
                case RANGE -> (int) ((long) i * count / nodes.size());
                case ROUND_ROBIN -> i % count;
                case HASH -> Math.floorMod(mix(node.hashCode()), count);
            };
            buckets.get(bucket).add(node);
        }

        Map<String, List<String>> adjacency = graph.adjacency();
        List<Partition> partitions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            List<String> partitionNodes = List.copyOf(buckets.get(i));
            Map<String, List<String>> local = new LinkedHashMap<>();
            for (String node : partitionNodes) {
                local.put(node, List.copyOf(adjacency.getOrDefault(node, List.of())));
            }
            partitions.add(new Partition(i, partitionNodes, local));
        }
        return partitions;
    }

    /**
     * Nombre d'arcs reliant deux partitions differentes. Ces arcs ne sont jamais
     * comptes deux fois : seul le noeud source porte le degre sortant.
     */
    public int crossPartitionEdges(GraphPayload graph, List<Partition> partitions) {
        Map<String, Integer> nodePartition = nodeToPartition(partitions);
        int cross = 0;
        for (Map.Entry<String, List<String>> entry : graph.adjacency().entrySet()) {
            Integer from = nodePartition.get(entry.getKey());
            for (String successor : entry.getValue()) {
                Integer to = nodePartition.get(successor);
                if (from != null && to != null && !from.equals(to)) {
                    cross++;
                }
            }
        }
        return cross;
    }

    public Map<String, Integer> nodeToPartition(List<Partition> partitions) {
        Map<String, Integer> mapping = new LinkedHashMap<>();
        for (Partition partition : partitions) {
            for (String node : partition.nodes()) {
                mapping.put(node, partition.index());
            }
        }
        return mapping;
    }

    /** Melange les bits de poids faible et fort pour eviter les motifs de hashCode. */
    private static int mix(int value) {
        int hash = value;
        hash ^= hash >>> 16;
        hash *= 0x7feb352d;
        hash ^= hash >>> 15;
        return hash;
    }
}
