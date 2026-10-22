package com.ing2.dining.graph.master;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.Edge;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.PartitionAssignment;
import com.ing2.dining.common.graph.PartitioningStrategy;
import com.ing2.dining.common.graph.ReachabilityResult;
import com.ing2.dining.graph.config.GraphProperties;
import com.ing2.dining.graph.config.WorkerEndpoint;
import com.ing2.dining.graph.partition.GraphPartitioner;
import com.ing2.dining.graph.web.dto.DegreeComputationResponse;
import com.ing2.dining.graph.web.dto.ReachabilityRequest;

class MasterServiceTest {

    private static final List<WorkerEndpoint> WORKERS = List.of(
            new WorkerEndpoint("worker-1", "memory://worker-1"),
            new WorkerEndpoint("worker-2", "memory://worker-2"),
            new WorkerEndpoint("worker-3", "memory://worker-3"));

    private InProcessWorkerTransport transport;
    private MasterService master;
    private GraphProperties properties;
    private final GraphGenerator generator = new GraphGenerator();

    @BeforeEach
    void setUp() {
        properties = new GraphProperties(
                "MASTER", "master", "in-process", PartitioningStrategy.ROUND_ROBIN,
                3, 2_000, 2, 10, 50f, 10, 1_000, WORKERS);
        transport = new InProcessWorkerTransport();
        master = new MasterService(transport, new GraphPartitioner(), properties);
    }

    @Test
    @DisplayName("le degre distribue est identique au calcul sequentiel")
    void distributedDegreeMatchesSequential() {
        GraphPayload graph = generator.generate(120, 4, 7);

        DegreeComputationResponse response = master.computeDegrees(graph, 3,
                PartitioningStrategy.ROUND_ROBIN, WORKERS);

        assertThat(response.degraded()).isFalse();
        assertThat(response.failures()).isEmpty();
        assertThat(response.workersUsed()).isNotEmpty();
        assertThat(response.nodeCount()).isEqualTo(120);
        assertThat(response.degrees()).isEqualTo(referenceDegrees(graph));
        assertThat(response.partitionCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("les trois strategies produisent le meme resultat")
    void allStrategiesAgree() {
        GraphPayload graph = generator.generate(80, 3, 11);
        Map<String, Integer> reference = referenceDegrees(graph);

        for (PartitioningStrategy strategy : PartitioningStrategy.values()) {
            DegreeComputationResponse response = master.computeDegrees(graph, 4, strategy, WORKERS);
            assertThat(response.degrees())
                    .as("strategie %s", strategy)
                    .isEqualTo(reference);
        }
    }

    @Test
    @DisplayName("le chemin retourne par le BFS distribue est valide")
    void reachabilityReturnsValidPath() {
        GraphPayload chain = chain(20);

        ReachabilityResult result = master.reachable(new ReachabilityRequest(
                chain, "n0", "n19", 3, PartitioningStrategy.ROUND_ROBIN));

        assertThat(result.reachable()).isTrue();
        assertThat(result.degraded()).isFalse();
        assertThat(result.path()).hasSize(20).startsWith("n0").endsWith("n19");
        assertPathIsValid(chain, result.path());
        assertThat(result.iterations()).isEqualTo(19);
    }

    @Test
    @DisplayName("un noeud non accessible est detecte")
    void unreachableTarget() {
        GraphPayload graph = new GraphPayload(List.of("a", "b", "c"),
                List.of(new Edge("a", "b")));

        ReachabilityResult result = master.reachable(new ReachabilityRequest(
                graph, "a", "c", 2, PartitioningStrategy.RANGE));

        assertThat(result.reachable()).isFalse();
        assertThat(result.path()).isEmpty();
        assertThat(result.visited()).isEqualTo(2);
    }

    @Test
    @DisplayName("source et cible identiques : chemin trivial")
    void sameSourceAndTarget() {
        ReachabilityResult result = master.reachable(new ReachabilityRequest(
                chain(5), "n2", "n2", 2, PartitioningStrategy.RANGE));

        assertThat(result.reachable()).isTrue();
        assertThat(result.path()).containsExactly("n2");
        assertThat(result.iterations()).isZero();
    }

    @Test
    @DisplayName("un Worker defaillant est contourne sans degrader le resultat")
    void survivesWorkerFailureByRedistribution() {
        GraphPayload graph = generator.generate(90, 4, 3);
        transport.injectFault("worker-2", com.ing2.dining.graph.worker.WorkerFaultInjector.Mode.ERROR, 0, 0);

        DegreeComputationResponse response = master.computeDegrees(graph, 3,
                PartitioningStrategy.ROUND_ROBIN, WORKERS);

        assertThat(response.degrees()).isEqualTo(referenceDegrees(graph));
        assertThat(response.failures()).isNotEmpty();
        // Les deux autres Workers ont repris les taches : aucun calcul local necessaire.
        assertThat(response.degraded()).isFalse();
        assertThat(response.workersUsed()).doesNotContain("worker-2");
    }

    @Test
    @DisplayName("tous les Workers en panne : repli local, resultat toujours correct")
    void fallsBackLocallyWhenAllWorkersFail() {
        GraphPayload graph = generator.generate(60, 3, 5);
        for (WorkerEndpoint worker : WORKERS) {
            transport.injectFault(worker.id(), com.ing2.dining.graph.worker.WorkerFaultInjector.Mode.ERROR, 0, 0);
        }

        DegreeComputationResponse response = master.computeDegrees(graph, 3,
                PartitioningStrategy.RANGE, WORKERS);

        assertThat(response.degraded()).isTrue();
        assertThat(response.degrees()).isEqualTo(referenceDegrees(graph));
        assertThat(response.workersUsed()).isEmpty();
        assertThat(response.failures()).hasSizeGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("le BFS reste correct lorsqu'un Worker tombe pendant l'expansion")
    void reachabilitySurvivesWorkerFailure() {
        GraphPayload chain = chain(20);
        WorkerTransport expandFailing = new WorkerTransport() {
            @Override
            public void assign(WorkerEndpoint worker, PartitionAssignment assignment) {
                transport.assign(worker, assignment);
            }

            @Override
            public com.ing2.dining.common.graph.DegreeResult degree(WorkerEndpoint worker, DegreeTask task) {
                return transport.degree(worker, task);
            }

            @Override
            public ExpansionResult expand(WorkerEndpoint worker, ExpansionRequest request) {
                if ("worker-2".equals(worker.id())) {
                    throw new WorkerUnavailableException(worker.id(), "panne simulee pendant l'expansion");
                }
                return transport.expand(worker, request);
            }

            @Override
            public boolean ping(WorkerEndpoint worker) {
                return transport.ping(worker);
            }
        };
        MasterService failingMaster = new MasterService(expandFailing, new GraphPartitioner(), properties);

        ReachabilityResult result = failingMaster.reachable(new ReachabilityRequest(
                chain, "n0", "n19", 3, PartitioningStrategy.ROUND_ROBIN));

        assertThat(result.reachable()).isTrue();
        assertThat(result.degraded()).isTrue();
        assertThat(result.path()).hasSize(20);
        assertPathIsValid(chain, result.path());
    }

    @Test
    @DisplayName("la liste des Workers expose leur etat")
    void reportsWorkerStatus() {
        assertThat(master.workers()).hasSize(3)
                .allSatisfy(info -> assertThat(info.status()).isEqualTo("UP"));
    }

    @Test
    @DisplayName("un graphe vide est refuse")
    void rejectsEmptyGraph() {
        assertThatThrownBy(() -> master.computeDegrees(new GraphPayload(List.of(), List.of()),
                2, PartitioningStrategy.RANGE, WORKERS))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("une source inconnue est refusee")
    void rejectsUnknownSource() {
        assertThatThrownBy(() -> master.reachable(new ReachabilityRequest(
                chain(4), "inconnu", "n1", 2, PartitioningStrategy.RANGE)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Map<String, Integer> referenceDegrees(GraphPayload graph) {
        Map<String, Integer> degrees = new TreeMap<>();
        graph.adjacency().forEach((node, successors) -> degrees.put(node, successors.size()));
        return degrees;
    }

    private static GraphPayload chain(int size) {
        List<String> nodes = IntStream.range(0, size).mapToObj(i -> "n" + i).toList();
        List<Edge> edges = IntStream.range(0, size - 1)
                .mapToObj(i -> new Edge("n" + i, "n" + (i + 1)))
                .toList();
        return new GraphPayload(nodes, edges);
    }

    private static void assertPathIsValid(GraphPayload graph, List<String> path) {
        Set<String> edges = new HashSet<>();
        graph.edges().forEach(edge -> edges.add(edge.from() + "->" + edge.to()));
        for (int i = 0; i < path.size() - 1; i++) {
            assertThat(edges).contains(path.get(i) + "->" + path.get(i + 1));
        }
    }
}
