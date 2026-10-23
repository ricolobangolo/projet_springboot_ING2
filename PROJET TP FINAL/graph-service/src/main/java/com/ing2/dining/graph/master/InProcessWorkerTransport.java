package com.ing2.dining.graph.master;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.PartitionAssignment;
import com.ing2.dining.graph.config.WorkerEndpoint;
import com.ing2.dining.graph.worker.WorkerFaultInjector;
import com.ing2.dining.graph.worker.WorkerService;
import com.ing2.dining.graph.worker.WorkerState;

/**
 * Transport en processus : chaque Worker logique possede son propre
 * {@link WorkerService}, exactement comme s'il s'agissait d'un autre microservice.
 *
 * <p>Utilise pour les tests d'integration, les benchmarks sans conteneurs et les
 * demonstrations locales. Il permet aussi d'injecter des pannes de maniere
 * deterministe via {@link #injectFault(String, WorkerFaultInjector.Mode, long, int)}.
 */
@Component
@ConditionalOnProperty(name = "app.graph.transport", havingValue = "in-process")
public class InProcessWorkerTransport implements WorkerTransport {

    private final Map<String, WorkerService> workers = new ConcurrentHashMap<>();

    private WorkerService worker(String workerId) {
        return workers.computeIfAbsent(workerId,
                id -> new WorkerService(id, new WorkerState(), new WorkerFaultInjector()));
    }

    @Override
    public void assign(WorkerEndpoint worker, PartitionAssignment assignment) {
        worker(worker.id()).acceptPartition(assignment);
    }

    @Override
    public DegreeResult degree(WorkerEndpoint worker, DegreeTask task) {
        return worker(worker.id()).computeDegree(task);
    }

    @Override
    public ExpansionResult expand(WorkerEndpoint worker, ExpansionRequest request) {
        return worker(worker.id()).expand(request);
    }

    @Override
    public boolean ping(WorkerEndpoint worker) {
        return true;
    }

    public void injectFault(String workerId, WorkerFaultInjector.Mode mode, long delayMs, int failures) {
        worker(workerId).faults().configure(mode, delayMs, failures);
    }

    public WorkerService.WorkerStatus status(String workerId) {
        return worker(workerId).status();
    }

    public void reset() {
        workers.values().forEach(WorkerService::reset);
    }
}
