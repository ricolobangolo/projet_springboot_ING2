package com.ing2.dining.graph.master;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.Partition;
import com.ing2.dining.common.graph.PartitionAssignment;
import com.ing2.dining.common.graph.PartitioningStrategy;
import com.ing2.dining.common.graph.ReachabilityResult;
import com.ing2.dining.common.graph.WorkerInfo;
import com.ing2.dining.graph.config.GraphProperties;
import com.ing2.dining.graph.config.WorkerEndpoint;
import com.ing2.dining.graph.partition.GraphPartitioner;
import com.ing2.dining.graph.web.dto.DegreeComputationRequest;
import com.ing2.dining.graph.web.dto.DegreeComputationResponse;
import com.ing2.dining.graph.web.dto.ReachabilityRequest;

/**
 * Chef d'orchestre de l'architecture Master-Worker (section 5).
 *
 * <p><b>Calcul du degre.</b> Le Master partitionne le graphe, envoie a chaque Worker
 * la liste d'adjacence de sa partition, collecte les resultats partiels et les
 * fusionne. Un noeud n'appartenant qu'a une seule partition, aucun arc n'est compte
 * deux fois, meme entre partitions.
 *
 * <p><b>Tolerance aux pannes.</b> Chaque appel est retente par Resilience4j, puis la
 * tache est redistribuee a un autre Worker (le Master renvoie la partition). Si aucun
 * Worker ne repond, le Master calcule la partition localement : le resultat reste
 * correct, seule la parallelisation est degradee.
 *
 * <p><b>Accessibilite.</b> BFS par frontieres successives. A chaque iteration, le
 * Master envoie la frontiere aux Workers proprietaires des noeuds ; chaque Worker
 * renvoie les successeurs des noeuds qu'il connait. Le Master deduplique les noeuds
 * visites et reconstruit un chemin via une table de parents.
 */
@Service
public class MasterService {

    private static final Logger log = LoggerFactory.getLogger(MasterService.class);
    private static final String LOCAL_WORKER = "master-local";

    private final WorkerTransport transport;
    private final GraphPartitioner partitioner;
    private final GraphProperties properties;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public MasterService(WorkerTransport transport, GraphPartitioner partitioner, GraphProperties properties) {
        this.transport = transport;
        this.partitioner = partitioner;
        this.properties = properties;
    }

    public DegreeComputationResponse computeDegrees(DegreeComputationRequest request) {
        if (request == null || request.graph() == null) {
            throw new IllegalArgumentException("le graphe est obligatoire");
        }
        return computeDegrees(request.graph(), request.partitions(), request.strategy(), properties.workers());
    }

    /**
     * Variante utilisee par le benchmark pour faire varier le nombre de Workers.
     * Les Workers conservant un instantane d'adjacence mutable, un calcul par Master
     * est execute a la fois afin d'eviter qu'une affectation ne remplace celle d'un BFS.
     */
    public synchronized DegreeComputationResponse computeDegrees(GraphPayload graph, Integer requestedPartitions,
                                                                 PartitioningStrategy requestedStrategy,
                                                                 List<WorkerEndpoint> workers) {
        validateGraph(graph);
        long start = System.nanoTime();

        PartitioningStrategy strategy = requestedStrategy == null ? properties.strategy() : requestedStrategy;
        int partitionCount = resolvePartitions(requestedPartitions, graph);
        List<Partition> partitions = partitioner.partition(graph, partitionCount, strategy);
        if (partitions.isEmpty()) {
            throw new GraphComputationException("aucune partition produite");
        }

        List<WorkerEndpoint> availableWorkers = workers == null ? List.of() : List.copyOf(workers);
        Map<String, DegreeResult> results = new ConcurrentHashMap<>();
        List<String> failures = new CopyOnWriteArrayList<>();
        Set<String> usedWorkers = ConcurrentHashMap.newKeySet();
        AtomicInteger attempts = new AtomicInteger();
        AtomicBoolean degraded = new AtomicBoolean(false);
        String computationId = UUID.randomUUID().toString();

        List<Future<?>> tasks = new ArrayList<>();
        for (Partition partition : partitions) {
            int preferred = partition.index() % Math.max(1, availableWorkers.size());
            String taskId = "degree-" + computationId + "-" + partition.index();
            tasks.add(executor.submit(() -> {
                DegreeResult result = runDegreeTask(taskId, partition, preferred, availableWorkers, failures,
                        usedWorkers, attempts, degraded);
                results.putIfAbsent(result.taskId(), result);
            }));
        }
        awaitAll(tasks, "calcul du degre");

        Map<String, Integer> merged = new TreeMap<>();
        for (DegreeResult result : results.values()) {
            merged.putAll(result.degrees());
        }

        Set<String> missing = new LinkedHashSet<>(graph.allNodes());
        missing.removeAll(merged.keySet());
        if (!missing.isEmpty()) {
            throw new GraphComputationException("resultats manquants pour " + missing.size()
                    + " noeud(s), par exemple " + missing.iterator().next());
        }

        long durationMs = (System.nanoTime() - start) / 1_000_000;
        return new DegreeComputationResponse(
                graph.nodeCount(),
                graph.edgeCount(),
                partitions.size(),
                partitioner.crossPartitionEdges(graph, partitions),
                strategy,
                merged,
                new ArrayList<>(new TreeSet<>(usedWorkers)),
                attempts.get(),
                List.copyOf(failures),
                degraded.get(),
                durationMs);
    }

    private DegreeResult runDegreeTask(String taskId, Partition partition, int preferred,
                                       List<WorkerEndpoint> workers, List<String> failures,
                                       Set<String> usedWorkers, AtomicInteger attempts,
                                       AtomicBoolean degraded) {
        for (int offset = 0; offset < workers.size(); offset++) {
            WorkerEndpoint worker = workers.get((preferred + offset) % workers.size());
            try {
                attempts.incrementAndGet();
                // La partition est (re)envoyee : indispensable si la tache est redistribuee.
                transport.assign(worker, new PartitionAssignment(worker.id(), partition.index(),
                        partition.adjacency()));
                DegreeResult result = transport.degree(worker,
                        new DegreeTask(taskId, partition.index(), partition.adjacency()));
                usedWorkers.add(worker.id());
                return result;
            } catch (RuntimeException e) {
                failures.add(worker.id() + " : " + e.getMessage());
                log.warn("Partition {} : Worker {} indisponible ({})", partition.index(),
                        worker.id(), e.getMessage());
            }
        }

        degraded.set(true);
        log.warn("Partition {} : calcul local apres indisponibilite de tous les Workers",
                partition.index());
        return localDegree(taskId, partition);
    }

    public synchronized ReachabilityResult reachable(ReachabilityRequest request) {
        if (request == null || request.graph() == null) {
            throw new IllegalArgumentException("le graphe est obligatoire");
        }
        GraphPayload graph = request.graph();
        validateGraph(graph);
        String source = request.source();
        String target = request.target();
        Set<String> allNodes = graph.allNodes();
        if (source == null || !allNodes.contains(source)) {
            throw new IllegalArgumentException("noeud source inconnu : " + source);
        }
        if (target == null || !allNodes.contains(target)) {
            throw new IllegalArgumentException("noeud cible inconnu : " + target);
        }

        long start = System.nanoTime();
        if (source.equals(target)) {
            return new ReachabilityResult(source, target, true, 1, 0,
                    List.of(), 0, List.of(source), false);
        }

        PartitioningStrategy strategy = request.strategy() == null ? properties.strategy() : request.strategy();
        int partitionCount = resolvePartitions(request.partitions(), graph);
        List<Partition> partitions = partitioner.partition(graph, partitionCount, strategy);
        Map<String, Integer> nodeToPartition = partitioner.nodeToPartition(partitions);
        List<WorkerEndpoint> workers = properties.workers();

        Set<String> usedWorkers = new TreeSet<>();
        AtomicBoolean degraded = new AtomicBoolean(false);
        Map<Integer, WorkerEndpoint> owners = assignPartitions(partitions, workers, degraded);

        Map<String, List<String>> localAdjacency = graph.adjacency();
        Set<String> visited = new LinkedHashSet<>();
        Map<String, String> parents = new LinkedHashMap<>();
        visited.add(source);
        parents.put(source, null);

        List<String> frontier = List.of(source);
        int iterations = 0;

        while (!frontier.isEmpty()) {
            iterations++;
            Map<String, List<String>> expansion = expandRound(
                    "bfs-" + iterations, frontier, nodeToPartition, owners, localAdjacency,
                    usedWorkers, degraded);
            List<String> next = new ArrayList<>();

            for (Map.Entry<String, List<String>> entry : new TreeMap<>(expansion).entrySet()) {
                for (String successor : entry.getValue()) {
                    if (visited.add(successor)) {
                        parents.put(successor, entry.getKey());
                        next.add(successor);
                    }
                }
            }
            frontier = next;
            if (visited.contains(target)) {
                break;
            }
        }

        long durationMs = (System.nanoTime() - start) / 1_000_000;
        boolean reachable = visited.contains(target);
        List<String> path = reachable ? buildPath(target, parents) : List.of();
        return new ReachabilityResult(source, target, reachable, visited.size(), iterations,
                List.copyOf(usedWorkers), durationMs, path, degraded.get());
    }

    /** Affecte chaque partition a un Worker ; en cas d'echec, la partition sera traitee localement. */
    private Map<Integer, WorkerEndpoint> assignPartitions(List<Partition> partitions,
                                                          List<WorkerEndpoint> workers,
                                                          AtomicBoolean degraded) {
        Map<Integer, WorkerEndpoint> owners = new ConcurrentHashMap<>();
        List<Future<?>> tasks = new ArrayList<>();
        for (Partition partition : partitions) {
            tasks.add(executor.submit(() -> {
                int preferred = partition.index() % Math.max(1, workers.size());
                for (int offset = 0; offset < workers.size(); offset++) {
                    WorkerEndpoint worker = workers.get((preferred + offset) % workers.size());
                    try {
                        transport.assign(worker, new PartitionAssignment(worker.id(), partition.index(),
                                partition.adjacency()));
                        owners.put(partition.index(), worker);
                        return;
                    } catch (RuntimeException e) {
                        log.warn("Affectation de la partition {} au Worker {} impossible : {}",
                                partition.index(), worker.id(), e.getMessage());
                    }
                }
                degraded.set(true);
                log.warn("Partition {} : aucun Worker disponible, expansion locale", partition.index());
            }));
        }
        awaitAll(tasks, "affectation des partitions");
        return owners;
    }

    private Map<String, List<String>> expandRound(String taskPrefix, List<String> frontier,
                                                  Map<String, Integer> nodeToPartition,
                                                  Map<Integer, WorkerEndpoint> owners,
                                                  Map<String, List<String>> localAdjacency,
                                                  Set<String> usedWorkers,
                                                  AtomicBoolean degraded) {
        Map<String, List<String>> edges = new ConcurrentHashMap<>();
        Map<WorkerEndpoint, List<String>> byWorker = new LinkedHashMap<>();
        List<String> localNodes = new ArrayList<>();

        for (String node : frontier) {
            Integer partition = nodeToPartition.get(node);
            WorkerEndpoint owner = partition == null ? null : owners.get(partition);
            if (owner == null) {
                localNodes.add(node);
            } else {
                byWorker.computeIfAbsent(owner, key -> new ArrayList<>()).add(node);
            }
        }

        if (!localNodes.isEmpty()) {
            degraded.set(true);
            expandLocally(localNodes, localAdjacency, edges);
        }

        List<Future<?>> tasks = new ArrayList<>();
        for (Map.Entry<WorkerEndpoint, List<String>> entry : byWorker.entrySet()) {
            WorkerEndpoint worker = entry.getKey();
            List<String> nodes = List.copyOf(entry.getValue());
            tasks.add(executor.submit(() -> {
                try {
                    ExpansionResult result = transport.expand(worker,
                            new ExpansionRequest(taskPrefix + "-" + worker.id(), nodes));
                    result.successors().forEach((from, successors) ->
                            edges.put(from, List.copyOf(successors)));
                    usedWorkers.add(worker.id());
                } catch (RuntimeException e) {
                    degraded.set(true);
                    log.warn("Expansion locale de {} noeud(s) apres panne du Worker {} : {}",
                            nodes.size(), worker.id(), e.getMessage());
                    expandLocally(nodes, localAdjacency, edges);
                }
            }));
        }
        awaitAll(tasks, "expansion de frontiere");
        return edges;
    }

    private static void expandLocally(List<String> nodes, Map<String, List<String>> adjacency,
                                      Map<String, List<String>> target) {
        for (String node : nodes) {
            target.put(node, List.copyOf(adjacency.getOrDefault(node, List.of())));
        }
    }

    public List<WorkerInfo> workers() {
        List<WorkerInfo> infos = new ArrayList<>();
        for (WorkerEndpoint worker : properties.workers()) {
            long start = System.nanoTime();
            boolean up = transport.ping(worker);
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            infos.add(new WorkerInfo(worker.id(), worker.url(), up ? "UP" : "DOWN", elapsed));
        }
        return infos;
    }

    private void awaitAll(List<Future<?>> tasks, String phase) {
        for (Future<?> task : tasks) {
            try {
                task.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GraphComputationException("interruption pendant " + phase, e);
            } catch (ExecutionException e) {
                throw new GraphComputationException("echec pendant " + phase + " : "
                        + e.getCause().getMessage(), e.getCause());
            }
        }
    }

    private static DegreeResult localDegree(String taskId, Partition partition) {
        Map<String, Integer> degrees = new TreeMap<>();
        partition.adjacency().forEach((node, successors) -> degrees.put(node, successors.size()));
        return new DegreeResult(taskId, LOCAL_WORKER, partition.index(), degrees, 0);
    }

    private static List<String> buildPath(String target, Map<String, String> parents) {
        List<String> reversed = new ArrayList<>();
        String current = target;
        while (current != null) {
            reversed.add(current);
            current = parents.get(current);
        }
        Collections.reverse(reversed);
        return List.copyOf(reversed);
    }

    private int resolvePartitions(Integer requested, GraphPayload graph) {
        int desired = requested == null || requested <= 0 ? properties.partitions() : requested;
        return Math.max(1, Math.min(desired, Math.max(1, graph.nodeCount())));
    }

    private static void validateGraph(GraphPayload graph) {
        if (graph == null || graph.nodeCount() == 0) {
            throw new IllegalArgumentException("le graphe doit contenir au moins un noeud");
        }
    }
}
