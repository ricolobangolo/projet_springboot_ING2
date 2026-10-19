package com.ing2.dining.monitor.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.monitor.config.MonitorProperties;

/**
 * Stockage en memoire des evenements recus.
 *
 * <p>Le moniteur conserve deux vues :
 * <ul>
 *   <li>un historique par philosophe, borne, utilise pour reconstruire son etat et
 *       ses statistiques (repas, attentes, fourchettes detenues) ;</li>
 *   <li>un flux global ordonne d'arrivee, utilise pour verifier l'invariant
 *       d'exclusion mutuelle sur les fourchettes.</li>
 * </ul>
 *
 * <p>Un cache d'identifiants bornes assure l'idempotence : un evenement retransmis
 * (timeout HTTP, re-livraison Kafka) n'est comptabilise qu'une seule fois.
 */
@Component
public class EventStore {

    private final int maxPerPhilosopher;
    private final int maxGlobal;

    private final Map<String, Deque<PhilosopherEvent>> byPhilosopher = new ConcurrentHashMap<>();
    private final Deque<PhilosopherEvent> global = new ConcurrentLinkedDeque<>();

    private final Set<String> seenEventIds;
    private final AtomicLong totalReceived = new AtomicLong();
    private final AtomicLong duplicates = new AtomicLong();

    public EventStore(MonitorProperties properties) {
        this.maxPerPhilosopher = properties.maxEventsPerPhilosopher();
        this.maxGlobal = properties.maxGlobalEvents();
        this.seenEventIds = java.util.Collections.newSetFromMap(
                java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                        return size() > properties.maxTrackedEventIds();
                    }
                }));
    }

    /**
     * Enregistre un evenement.
     *
     * @return vrai si l'evenement est nouveau, faux s'il s'agit d'une retransmission
     */
    public boolean record(PhilosopherEvent event) {
        totalReceived.incrementAndGet();
        if (!seenEventIds.add(event.eventId())) {
            duplicates.incrementAndGet();
            return false;
        }

        Deque<PhilosopherEvent> history = byPhilosopher.computeIfAbsent(
                event.philosopherId(), id -> new ArrayDeque<>());
        synchronized (history) {
            history.addLast(event);
            while (history.size() > maxPerPhilosopher) {
                history.removeFirst();
            }
        }

        global.addLast(event);
        while (global.size() > maxGlobal) {
            global.pollFirst();
        }
        return true;
    }

    public int recordAll(List<PhilosopherEvent> events) {
        int recorded = 0;
        for (PhilosopherEvent event : events) {
            if (record(event)) {
                recorded++;
            }
        }
        return recorded;
    }

    /** Historique d'un philosophe, du plus ancien au plus recent. */
    public List<PhilosopherEvent> history(String philosopherId) {
        Deque<PhilosopherEvent> history = byPhilosopher.get(philosopherId);
        if (history == null) {
            return List.of();
        }
        synchronized (history) {
            return List.copyOf(history);
        }
    }

    /** Historique global, ordonne d'arrivee, limite aux {@code limit} derniers. */
    public List<PhilosopherEvent> all(int limit) {
        List<PhilosopherEvent> snapshot = List.copyOf(global);
        if (limit <= 0 || snapshot.size() <= limit) {
            return snapshot;
        }
        return snapshot.subList(snapshot.size() - limit, snapshot.size());
    }

    public Set<String> philosophers() {
        return Set.copyOf(byPhilosopher.keySet());
    }

    public long totalReceived() {
        return totalReceived.get();
    }

    public long duplicates() {
        return duplicates.get();
    }

    public int storedEvents() {
        return global.size();
    }

    public void clear() {
        byPhilosopher.clear();
        global.clear();
        seenEventIds.clear();
        totalReceived.set(0);
        duplicates.set(0);
    }
}
