package com.ing2.dining.monitor.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.monitor.domain.DashboardSnapshot;
import com.ing2.dining.monitor.service.DashboardService;
import com.ing2.dining.monitor.service.EventBroadcaster;
import com.ing2.dining.monitor.service.EventStore;

/**
 * API du moniteur et alimentation du tableau de bord.
 */
@RestController
@RequestMapping("/api")
public class MonitorController {

    private final EventStore store;
    private final EventBroadcaster broadcaster;
    private final DashboardService dashboardService;

    public MonitorController(EventStore store, EventBroadcaster broadcaster, DashboardService dashboardService) {
        this.store = store;
        this.broadcaster = broadcaster;
        this.dashboardService = dashboardService;
    }

    /** Reception d'un evenement horodate emis par un philosophe. */
    @PostMapping("/events")
    public ResponseEntity<Map<String, Object>> ingest(@RequestBody PhilosopherEvent event) {
        boolean accepted = store.record(event);
        if (accepted) {
            broadcaster.publish(event);
        }
        return ResponseEntity.accepted().body(Map.of(
                "accepted", accepted,
                "duplicate", !accepted,
                "eventId", event.eventId()));
    }

    /** Reception par lot (utilisee par les scripts de demonstration et les tests). */
    @PostMapping("/events/batch")
    public ResponseEntity<Map<String, Object>> ingestBatch(@RequestBody List<PhilosopherEvent> events) {
        int recorded = 0;
        for (PhilosopherEvent event : events) {
            if (store.record(event)) {
                broadcaster.publish(event);
                recorded++;
            }
        }
        return ResponseEntity.accepted().body(Map.of(
                "received", events.size(),
                "recorded", recorded));
    }

    @GetMapping("/events")
    public List<PhilosopherEvent> events(@RequestParam(required = false) String philosopherId,
                                         @RequestParam(defaultValue = "200") int limit) {
        return philosopherId == null ? store.all(limit) : store.history(philosopherId);
    }

    @GetMapping("/philosophers")
    public List<String> philosophers() {
        return store.philosophers().stream().sorted().toList();
    }

    @GetMapping("/dashboard")
    public DashboardSnapshot dashboard() {
        return dashboardService.snapshot();
    }

    @GetMapping("/dashboard/conflicts")
    public Object conflicts() {
        return dashboardService.detectConflicts();
    }

    /** Flux temps reel consomme par le tableau de bord. */
    @GetMapping(path = "/events/stream", produces = "text/event-stream")
    public SseEmitter stream() {
        return broadcaster.subscribe();
    }

    @GetMapping("/monitor/stats")
    public Map<String, Object> stats() {
        return Map.of(
                "totalReceived", store.totalReceived(),
                "stored", store.storedEvents(),
                "duplicates", store.duplicates(),
                "philosophers", store.philosophers().size(),
                "subscribers", broadcaster.subscribers());
    }

    @PostMapping("/monitor/reset")
    public Map<String, Object> reset() {
        store.clear();
        return stats();
    }
}
