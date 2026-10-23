package com.ing2.dining.graph.worker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.PartitionAssignment;

/**
 * Logique metier d'un Worker.
 *
 * <p>Un Worker ne connait que les partitions que le Master lui a attribuees. Il :
 * <ul>
 *   <li>calcule le degre sortant des noeuds d'une tache (une seule fois par tache) ;</li>
 *   <li>repond aux expansions de frontiere du BFS distribue en renvoyant les
 *       successeurs des noeuds qu'il possede ;</li>
 *   <li>applique les pannes injectees pour les tests de resilience.</li>
 * </ul>
 */
public class WorkerService {

    private final String workerId;
    private final WorkerState state;
    private final WorkerFaultInjector faults;

    public WorkerService(String workerId, WorkerState state, WorkerFaultInjector faults) {
        this.workerId = workerId;
        this.state = state;
        this.faults = faults;
    }

    public String workerId() {
        return workerId;
    }

    public void acceptPartition(PartitionAssignment assignment) {
        faults.checkpoint();
        state.assign(assignment.partition(), assignment.adjacency());
    }

    public DegreeResult computeDegree(DegreeTask task) {
        faults.checkpoint();
        DegreeResult cached = state.completed(task.taskId());
        if (cached != null) {
            return cached;
        }

        long start = System.nanoTime();
        Map<String, Integer> degrees = new TreeMap<>();
        task.adjacency().forEach((node, successors) -> degrees.put(node, successors.size()));
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        DegreeResult result = new DegreeResult(task.taskId(), workerId, task.partition(), degrees, durationMs);
        state.remember(result);
        return result;
    }

    public ExpansionResult expand(ExpansionRequest request) {
        faults.checkpoint();

        Map<String, List<String>> successors = new LinkedHashMap<>();
        List<String> handled = new ArrayList<>();
        for (String node : request.frontier()) {
            List<String> adjacency = state.adjacencyOf(node);
            if (adjacency != null) {
                successors.put(node, List.copyOf(adjacency));
                handled.add(node);
            }
        }
        return new ExpansionResult(request.taskId(), workerId, successors, handled);
    }

    public WorkerStatus status() {
        return new WorkerStatus(workerId, state.partitionCount(), state.ownedNodeCount(),
                state.completedTaskCount(), faults.snapshot());
    }

    public void reset() {
        state.clear();
        faults.reset();
    }

    public WorkerFaultInjector faults() {
        return faults;
    }

    /** Etat expose par {@code GET /api/worker/info}. */
    public record WorkerStatus(
            String workerId,
            int partitions,
            int ownedNodes,
            int completedTasks,
            WorkerFaultInjector.Snapshot faults) {
    }
}
