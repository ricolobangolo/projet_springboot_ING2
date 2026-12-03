package com.ing2.dining.monitor.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.monitor.config.MonitorProperties;
import com.ing2.dining.monitor.domain.DashboardSnapshot;
import com.ing2.dining.monitor.domain.ForkConflict;
import com.ing2.dining.monitor.domain.PhilosopherView;

/**
 * Reconstruction de l'etat du systeme a partir des evenements horodates.
 *
 * <p>Deux analyses sont menees :
 * <ol>
 *   <li><b>par philosophe</b> : rejeu de son historique (ordonne par horloge logique)
 *       pour determiner son etat courant, ses repas, ses fourchettes detenues et ses
 *       temps d'attente ;</li>
 *   <li><b>globale</b> : parcours du flux d'arrivee pour detecter une fourchette
 *       detenue par deux philosophes en meme temps, ce qui constitue une violation de
 *       l'exclusion mutuelle.</li>
 * </ol>
 */
@Service
public class DashboardService {

    private final EventStore store;
    private final MonitorProperties properties;

    public DashboardService(EventStore store, MonitorProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    public DashboardSnapshot snapshot() {
        Instant now = Instant.now();
        Set<String> ids = store.philosophers();

        List<PhilosopherView> views = new ArrayList<>(ids.size());
        for (String id : ids.stream().sorted().toList()) {
            views.add(view(id, now));
        }

        long totalMeals = views.stream().mapToLong(PhilosopherView::meals).sum();
        long waiting = views.stream().filter(v -> "HUNGRY".equals(v.state())).count();
        List<String> starved = views.stream()
                .filter(PhilosopherView::starved)
                .map(PhilosopherView::philosopherId)
                .toList();
        long denials = store.all(0).stream()
                .filter(e -> e.type() == EventType.FORK_DENIED || e.type() == EventType.LOCK_DENIED)
                .count();

        return new DashboardSnapshot(now, ids.size(), store.storedEvents(), totalMeals, denials,
                waiting, starved, detectConflicts(), views);
    }

    private PhilosopherView view(String philosopherId, Instant now) {
        List<PhilosopherEvent> history = new ArrayList<>(store.history(philosopherId));
        /*
         * L'ordre de reception peut differer de l'ordre d'emission (HTTP/Kafka).
         * Lamport est local au processus et repart de zero apres un redemarrage : le
         * wall-clock place donc les generations successives, Lamport departage les
         * evenements emis au meme instant.
         */
        history.sort(Comparator.comparing(PhilosopherEvent::wallClock)
                .thenComparingLong(PhilosopherEvent::lamportClock)
                .thenComparing(PhilosopherEvent::eventId));

        String state = "THINKING";
        long meals = 0;
        long lamport = 0;
        Instant lastEventAt = null;
        Instant hungryAt = null;
        Set<Integer> forks = new LinkedHashSet<>();
        List<Long> waitSamples = new ArrayList<>();

        for (PhilosopherEvent event : history) {
            lamport = Math.max(lamport, event.lamportClock());
            lastEventAt = event.wallClock();

            switch (event.type()) {
                case HUNGRY -> {
                    state = "HUNGRY";
                    hungryAt = event.wallClock();
                }
                case EATING -> {
                    state = "EATING";
                    meals++;
                    forks.addAll(event.forks());
                    if (hungryAt != null) {
                        waitSamples.add(Math.max(0, Duration.between(hungryAt, event.wallClock()).toMillis()));
                        hungryAt = null;
                    }
                }
                case DONE, THINKING -> {
                    state = "THINKING";
                    forks.clear();
                }
                case FORK_ACQUIRED, LOCK_ACQUIRED -> forks.addAll(event.forks());
                case FORK_RELEASED, LOCK_RELEASED -> forks.removeAll(event.forks());
                default -> {
                    // FORK_DENIED, LOCK_DENIED, TOKEN_*, REQUEST_*, ERROR : sans effet sur l'etat.
                }
            }
        }

        Long waitingSinceMs = (hungryAt != null && "HUNGRY".equals(state))
                ? Duration.between(hungryAt, now).toMillis()
                : null;
        boolean starved = waitingSinceMs != null && waitingSinceMs > properties.starvationThresholdMs();
        Double averageWaitMs = waitSamples.isEmpty()
                ? null
                : waitSamples.stream().mapToLong(Long::longValue).average().orElse(0.0);

        return new PhilosopherView(philosopherId, state, meals, lamport, lastEventAt,
                List.copyOf(forks), waitingSinceMs, starved, averageWaitMs, history.size());
    }

    /**
     * Detection des violations d'exclusion mutuelle a partir du flux global.
     * L'ordre d'arrivee est utilise : il suffit pour reperer une acquisition alors
     * qu'une fourchette est deja detenue, sans liberation intermediaire.
     */
    public List<ForkConflict> detectConflicts() {
        Map<Integer, String> holders = new HashMap<>();
        List<ForkConflict> conflicts = new ArrayList<>();

        for (PhilosopherEvent event : store.all(0)) {
            switch (event.type()) {
                case FORK_ACQUIRED, LOCK_ACQUIRED, EATING -> {
                    for (Integer forkId : event.forks()) {
                        String previous = holders.put(forkId, event.philosopherId());
                        if (previous != null && !previous.equals(event.philosopherId())) {
                            conflicts.add(new ForkConflict(forkId, previous, event.philosopherId(),
                                    event.wallClock()));
                        }
                    }
                }
                case FORK_RELEASED, LOCK_RELEASED -> {
                    for (Integer forkId : event.forks()) {
                        holders.remove(forkId, event.philosopherId());
                    }
                }
                case DONE, THINKING ->
                        holders.entrySet().removeIf(entry -> entry.getValue().equals(event.philosopherId()));
                default -> {
                    // autres evenements : sans effet sur la detention des fourchettes
                }
            }
        }
        return conflicts;
    }
}
