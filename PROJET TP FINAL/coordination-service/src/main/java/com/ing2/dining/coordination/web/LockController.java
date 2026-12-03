package com.ing2.dining.coordination.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.common.lock.LockState;
import com.ing2.dining.coordination.config.CoordinationProperties;
import com.ing2.dining.coordination.service.DistributedLockManager;

import jakarta.validation.Valid;

/**
 * API de verrouillage distribue consommee par les philosophes en mode ZOOKEEPER.
 */
@RestController
@RequestMapping("/api")
public class LockController {

    private final DistributedLockManager lockManager;
    private final CoordinationProperties properties;

    public LockController(DistributedLockManager lockManager, CoordinationProperties properties) {
        this.lockManager = lockManager;
        this.properties = properties;
    }

    @PostMapping("/locks/{lockName}/acquire")
    public LockResponse acquire(@PathVariable String lockName, @Valid @RequestBody LockRequest request) {
        return lockManager.acquire(lockName, request);
    }

    @PostMapping("/locks/{lockName}/renew")
    public ResponseEntity<Void> renew(@PathVariable String lockName,
                                      @Valid @RequestBody LockRenewalRequest request) {
        return lockManager.renew(lockName, request)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @PostMapping("/locks/{lockName}/release")
    public ResponseEntity<Map<String, Object>> release(@PathVariable String lockName,
                                                       @Valid @RequestBody LockReleaseRequest request) {
        boolean released = lockManager.release(lockName, request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("released", released);
        body.put("lockName", lockName);
        body.put("ownerId", request.ownerId());
        return ResponseEntity.status(released ? 200 : 409).body(body);
    }

    @GetMapping("/locks")
    public List<LockState> locks() {
        return lockManager.locks();
    }

    @GetMapping("/locks/{lockName}")
    public ResponseEntity<LockState> lock(@PathVariable String lockName) {
        return lockManager.locks().stream()
                .filter(state -> state.lockName().equals(lockName))
                .findFirst()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/locks/reset")
    public Map<String, Object> reset() {
        lockManager.reset();
        return Map.of("reset", true, "backend", lockManager.backend());
    }

    @GetMapping("/coordination/info")
    public Map<String, Object> info() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("backend", lockManager.backend());
        info.put("connectString", properties.connectString());
        info.put("namespace", properties.namespace());
        info.put("heldLocks", lockManager.locks().size());
        return info;
    }
}
