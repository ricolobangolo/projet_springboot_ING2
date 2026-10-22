package com.ing2.dining.graph.master;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.PartitioningStrategy;
import com.ing2.dining.graph.config.GraphProperties;
import com.ing2.dining.graph.config.WorkerEndpoint;
import com.ing2.dining.graph.web.dto.BenchmarkRequest;
import com.ing2.dining.graph.web.dto.BenchmarkResponse;
import com.ing2.dining.graph.web.dto.BenchmarkRun;
import com.ing2.dining.graph.web.dto.DegreeComputationResponse;

/**
 * Benchmark Master-Worker (point 7 de la section 5).
 *
 * <p>Compare le calcul sequentiel de reference a des calculs distribues avec un nombre
 * croissant de Workers, pour une taille de graphe donnee. Toutes les configurations
 * sont verifiees : le resultat distribue doit etre identique a la reference.
 */
@Service
public class BenchmarkService {

    private final MasterService master;
    private final GraphGenerator generator;
    private final GraphProperties properties;

    public BenchmarkService(MasterService master, GraphGenerator generator, GraphProperties properties) {
        this.master = master;
        this.generator = generator;
        this.properties = properties;
    }

    public BenchmarkResponse run(BenchmarkRequest request) {
        int nodes = request == null || request.nodes() == null ? 1_000 : clamp(request.nodes(), 1, 200_000);
        int averageDegree = request == null || request.averageDegree() == null
                ? 4 : clamp(request.averageDegree(), 0, 64);
        int repetitions = request == null || request.repetitions() == null
                ? 2 : clamp(request.repetitions(), 1, 10);
        long seed = request == null || request.seed() == null ? 42L : request.seed();
        PartitioningStrategy strategy = request == null || request.strategy() == null
                ? properties.strategy() : request.strategy();

        GraphPayload graph = generator.generate(nodes, averageDegree, seed);
        Map<String, Integer> reference = referenceDegrees(graph);

        long sequentialStart = System.nanoTime();
        Map<String, Integer> sequential = referenceDegrees(graph);
        long sequentialMs = Math.max(0, (System.nanoTime() - sequentialStart) / 1_000_000);

        int availableWorkers = Math.max(1, properties.workers().size());
        int maxWorkers = request == null || request.maxWorkers() == null
                ? availableWorkers
                : clamp(request.maxWorkers(), 1, availableWorkers);

        List<BenchmarkRun> runs = new ArrayList<>();
        for (int workers = 1; workers <= maxWorkers; workers++) {
            List<WorkerEndpoint> subset = properties.workers().subList(0, workers);
            long totalMs = 0;
            long minMs = Long.MAX_VALUE;
            long maxMs = 0;
            boolean correct = true;

            for (int repetition = 0; repetition < repetitions; repetition++) {
                DegreeComputationResponse response = master.computeDegrees(
                        graph, workers, strategy, subset);
                long elapsed = Math.max(0, response.durationMs());
                totalMs += elapsed;
                minMs = Math.min(minMs, elapsed);
                maxMs = Math.max(maxMs, elapsed);
                correct &= reference.equals(response.degrees());
            }

            double averageMs = totalMs / (double) repetitions;
            double speedup = sequentialMs <= 0 ? 0 : sequentialMs / Math.max(1, averageMs);
            runs.add(new BenchmarkRun(workers, averageMs, minMs, maxMs, speedup, correct));
        }

        double effectiveDegree = graph.nodeCount() == 0
                ? 0 : graph.edgeCount() / (double) graph.nodeCount();
        return new BenchmarkResponse(graph.nodeCount(), graph.edgeCount(), effectiveDegree,
                sequentialMs, runs);
    }

    private static Map<String, Integer> referenceDegrees(GraphPayload graph) {
        Map<String, Integer> degrees = new TreeMap<>();
        graph.adjacency().forEach((node, successors) -> degrees.put(node, successors.size()));
        return degrees;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
