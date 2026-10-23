package com.ing2.dining.supervisor.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ing2.dining.common.domain.ForkRequest;
import com.ing2.dining.common.domain.ForkResponse;
import com.ing2.dining.common.domain.ForkState;
import com.ing2.dining.supervisor.domain.ForkViolation;
import com.ing2.dining.supervisor.service.ForkRegistry;
import com.ing2.dining.supervisor.service.ForkRegistry.Stats;
import com.ing2.dining.supervisor.service.RaceDemoService;
import com.ing2.dining.supervisor.service.RaceDemoService.DemoResult;

import jakarta.validation.Valid;

/**
 * API REST du superviseur de fourchettes.
 *
 * <ul>
 *   <li>{@code POST /api/forks/acquire} : acquisition avec le mode courant ;</li>
 *   <li>{@code POST /api/forks/acquire-unsafe} : force le chemin non verrouille ;</li>
 *   <li>{@code POST /api/forks/release} : liberation des fourchettes detenues ;</li>
 *   <li>{@code GET  /api/forks} : etat des fourchettes ;</li>
 *   <li>{@code POST /api/supervisor/mode} : bascule verrouille / non verrouille ;</li>
 *   <li>{@code POST /api/supervisor/demo/race} : scenario de concurrence (section 3.1).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api")
public class SupervisorController {

    private final ForkRegistry registry;
    private final RaceDemoService raceDemoService;

    public SupervisorController(ForkRegistry registry, RaceDemoService raceDemoService) {
        this.registry = registry;
        this.raceDemoService = raceDemoService;
    }

    @PostMapping("/forks/acquire")
    public ForkResponse acquire(@Valid @RequestBody ForkRequest request) {
        return registry.acquire(request.philosopherId(), request.forkIds());
    }

    @PostMapping("/forks/acquire-unsafe")
    public ForkResponse acquireUnsafe(@Valid @RequestBody ForkRequest request) {
        return registry.acquireUnsafe(request.philosopherId(), request.forkIds());
    }

    @PostMapping("/forks/release")
    public ForkResponse release(@Valid @RequestBody ForkRequest request) {
        return registry.release(request.philosopherId(), request.forkIds());
    }

    @PostMapping("/forks/release-unsafe")
    public ForkResponse releaseUnsafe(@Valid @RequestBody ForkRequest request) {
        return registry.releaseUnsafe(request.philosopherId(), request.forkIds());
    }

    @GetMapping("/forks")
    public List<ForkState> forks() {
        return registry.snapshot();
    }

    @GetMapping("/forks/{forkId}")
    public ResponseEntity<ForkState> fork(@PathVariable int forkId) {
        return registry.fork(forkId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/supervisor/info")
    public Map<String, Object> info() {
        return registry.info();
    }

    @GetMapping("/supervisor/stats")
    public Stats stats() {
        return registry.stats();
    }

    @GetMapping("/supervisor/violations")
    public List<ForkViolation> violations() {
        return registry.violations();
    }

    @PostMapping("/supervisor/mode")
    public Map<String, Object> mode(@RequestParam boolean locked) {
        registry.setLocked(locked);
        return registry.info();
    }

    @PostMapping("/supervisor/unsafe-delay")
    public Map<String, Object> unsafeDelay(@RequestParam long micros) {
        registry.setUnsafeDelayMicros(micros);
        return registry.info();
    }

    @PostMapping("/supervisor/reset")
    public Map<String, Object> reset() {
        registry.reset();
        return registry.info();
    }

    @PostMapping("/supervisor/demo/race")
    public DemoResult race(@RequestParam(defaultValue = "8") int philosophers,
                           @RequestParam(defaultValue = "200") int rounds,
                           @RequestParam(defaultValue = "false") boolean locked,
                           @RequestParam(required = false) List<Integer> forkIds) {
        return raceDemoService.run(philosophers, rounds, locked, forkIds);
    }
}
