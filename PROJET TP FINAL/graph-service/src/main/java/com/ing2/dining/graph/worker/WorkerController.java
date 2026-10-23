package com.ing2.dining.graph.worker;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ing2.dining.common.graph.DegreeResult;
import com.ing2.dining.common.graph.DegreeTask;
import com.ing2.dining.common.graph.ExpansionRequest;
import com.ing2.dining.common.graph.ExpansionResult;
import com.ing2.dining.common.graph.PartitionAssignment;

/**
 * API d'un Worker.
 *
 * <p>Le Master pousse une partition ({@code /partitions}), envoie une tache de degre
 * ({@code /degree}) ou une frontiere de BFS ({@code /expand}). Les points
 * {@code /fault} et {@code /reset} servent uniquement aux scenarios de panne.
 */
@RestController
@RequestMapping("/api/worker")
public class WorkerController {

    private final WorkerService worker;

    public WorkerController(WorkerService worker) {
        this.worker = worker;
    }

    @GetMapping("/info")
    public WorkerService.WorkerStatus info() {
        return worker.status();
    }

    @PostMapping("/partitions")
    public Map<String, Object> acceptPartition(@RequestBody PartitionAssignment assignment) {
        worker.acceptPartition(assignment);
        return Map.of("accepted", true, "workerId", worker.workerId(),
                "partition", assignment.partition(), "nodes", assignment.adjacency().size());
    }

    @PostMapping("/degree")
    public DegreeResult degree(@RequestBody DegreeTask task) {
        return worker.computeDegree(task);
    }

    @PostMapping("/expand")
    public ExpansionResult expand(@RequestBody ExpansionRequest request) {
        return worker.expand(request);
    }

    @PostMapping("/fault")
    public WorkerService.WorkerStatus fault(@RequestBody FaultRequest request) {
        WorkerFaultInjector.Mode mode = WorkerFaultInjector.Mode.valueOf(
                request.mode() == null ? "NONE" : request.mode().trim().toUpperCase());
        worker.faults().configure(mode, request.delayMs(), request.failures());
        return worker.status();
    }

    @PostMapping("/reset")
    public Map<String, Object> reset() {
        worker.reset();
        return Map.of("reset", true, "workerId", worker.workerId());
    }
}
