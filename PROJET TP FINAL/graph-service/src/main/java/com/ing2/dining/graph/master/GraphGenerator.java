package com.ing2.dining.graph.master;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;

import com.ing2.dining.common.graph.Edge;
import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.graph.web.dto.GraphGenerationRequest;

/**
 * Generateur de graphes synthetiques pour les demonstrations et les benchmarks.
 *
 * <p>Le graphe contient une chaine {@code n0 -> n1 -> ... -> n(n-1)} qui garantit
 * l'accessibilite entre noeuds consecutifs, puis des arcs aleatoires jusqu'au degre
 * moyen demande. Les doublons sont elimines.
 */
@Component
public class GraphGenerator {

    private static final int MAX_NODES = 200_000;
    private static final int MAX_AVERAGE_DEGREE = 64;
    private static final long MAX_GENERATED_EDGES = 250_000;

    public GraphPayload generate(GraphGenerationRequest request) {
        int nodes = request.nodes() == null ? 1_000 : clamp(request.nodes(), 1, MAX_NODES);
        int averageDegree = request.averageDegree() == null ? 4 : clamp(request.averageDegree(), 0, MAX_AVERAGE_DEGREE);
        long seed = request.seed() == null ? 42L : request.seed();
        return generate(nodes, averageDegree, seed);
    }

    public GraphPayload generate(int nodes, int averageDegree, long seed) {
        int count = clamp(nodes, 1, MAX_NODES);
        int degree = clamp(averageDegree, 0, MAX_AVERAGE_DEGREE);

        List<String> nodeNames = IntStream.range(0, count)
                .mapToObj(i -> "n" + i)
                .toList();

        List<Edge> edges = new ArrayList<>();
        Set<Long> seen = new HashSet<>();

        // Chaine de connexion : garantit un chemin entre noeuds consecutifs.
        for (int i = 0; i < count - 1; i++) {
            addEdge(edges, seen, i, i + 1);
        }

        long targetEdges = Math.min((long) count * degree, MAX_GENERATED_EDGES);
        Random random = new Random(seed);
        int attempts = 0;
        long maxAttempts = targetEdges * 4 + 100;
        while (edges.size() < targetEdges && attempts < maxAttempts) {
            int from = random.nextInt(count);
            int to = random.nextInt(count);
            if (from != to) {
                addEdge(edges, seen, from, to);
            }
            attempts++;
        }

        return new GraphPayload(nodeNames, edges);
    }

    private static void addEdge(List<Edge> edges, Set<Long> seen, int from, int to) {
        long key = ((long) from << 32) | (to & 0xffffffffL);
        if (seen.add(key)) {
            edges.add(new Edge("n" + from, "n" + to));
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
