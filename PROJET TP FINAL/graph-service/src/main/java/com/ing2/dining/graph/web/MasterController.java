package com.ing2.dining.graph.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.common.graph.ReachabilityResult;
import com.ing2.dining.common.graph.WorkerInfo;
import com.ing2.dining.graph.config.GraphProperties;
import com.ing2.dining.graph.master.BenchmarkService;
import com.ing2.dining.graph.master.GraphGenerator;
import com.ing2.dining.graph.master.MasterService;
import com.ing2.dining.graph.web.dto.BenchmarkRequest;
import com.ing2.dining.graph.web.dto.BenchmarkResponse;
import com.ing2.dining.graph.web.dto.DegreeComputationRequest;
import com.ing2.dining.graph.web.dto.DegreeComputationResponse;
import com.ing2.dining.graph.web.dto.GraphGenerationRequest;
import com.ing2.dining.graph.web.dto.ReachabilityRequest;

/**
 * API du Master.
 */
@RestController
@RequestMapping("/api/master")
public class MasterController {

    private final MasterService master;
    private final BenchmarkService benchmark;
    private final GraphGenerator generator;
    private final GraphProperties properties;

    public MasterController(MasterService master, BenchmarkService benchmark,
                            GraphGenerator generator, GraphProperties properties) {
        this.master = master;
        this.benchmark = benchmark;
        this.generator = generator;
        this.properties = properties;
    }

    @PostMapping("/degree")
    public DegreeComputationResponse degree(@RequestBody DegreeComputationRequest request) {
        return master.computeDegrees(request);
    }

    @PostMapping("/reachability")
    public ReachabilityResult reachability(@RequestBody ReachabilityRequest request) {
        return master.reachable(request);
    }

    @PostMapping("/graph")
    public GraphPayload generate(@RequestBody GraphGenerationRequest request) {
        return generator.generate(request);
    }

    @PostMapping("/benchmark")
    public BenchmarkResponse benchmark(@RequestBody BenchmarkRequest request) {
        return benchmark.run(request);
    }

    @GetMapping("/workers")
    public List<WorkerInfo> workers() {
        return master.workers();
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("role", properties.role());
        info.put("workerId", properties.workerId());
        info.put("transport", properties.transport());
        info.put("strategy", properties.strategy());
        info.put("partitions", properties.partitions());
        info.put("workers", properties.workers());
        info.put("workerTimeoutMs", properties.workerTimeoutMs());
        info.put("maxAttempts", properties.maxAttempts());
        return info;
    }
}
