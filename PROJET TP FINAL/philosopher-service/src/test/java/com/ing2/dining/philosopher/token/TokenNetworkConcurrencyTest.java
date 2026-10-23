package com.ing2.dining.philosopher.token;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.clock.LamportClock;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.event.EventPublisher;

/**
 * Test de concurrence du protocole distribue a jetons.
 *
 * <p>Cinq philosophes, cinq jetons, executes simultanement dans la meme JVM et relies
 * par un reseau en memoire. Le test verifie trois proprietes :
 * <ul>
 *   <li><b>exclusion mutuelle</b> : une fourchette n'est jamais detenue par deux
 *       philosophes en meme temps ;</li>
 *   <li><b>progression</b> : le systeme termine sans interblocage ;</li>
 *   <li><b>equite</b> : chaque philosophe obtient le nombre de repas demande, aucun
 *       n'est prive indefiniment.</li>
 * </ul>
 */
class TokenNetworkConcurrencyTest {

    private static final int PHILOSOPHERS = 5;
    private static final int MEALS_PER_PHILOSOPHER = 5;

    @Test
    @DisplayName("5 philosophes concurrents : exclusion mutuelle, progression et equite")
    void fivePhilosophersEatWithoutViolationNorStarvation() throws Exception {
        InMemoryNetwork network = new InMemoryNetwork();
        List<PhilosopherEvent> events = new CopyOnWriteArrayList<>();
        EventPublisher publisher = events::add;

        List<TokenProtocol> protocols = new ArrayList<>();
        List<List<Integer>> wantedForks = new ArrayList<>();
        Map<String, String> peerUrls = new LinkedHashMap<>();
        for (int i = 1; i <= PHILOSOPHERS; i++) {
            peerUrls.put("P" + i, "memory://P" + i);
        }

        for (int i = 1; i <= PHILOSOPHERS; i++) {
            String id = "P" + i;
            int firstFork = i;
            int secondFork = (i % PHILOSOPHERS) + 1;
            List<Integer> forks = List.of(firstFork, secondFork);

            Map<String, String> peers = new LinkedHashMap<>(peerUrls);
            peers.remove(id);

            PhilosopherProperties properties = new PhilosopherProperties(
                    id, EatingMode.TOKEN, PHILOSOPHERS, forks,
                    "http://monitor", "http://supervisor", "http://coordination",
                    peers, 1, 2, 1, 2, 1, 3000, 5, 0, 500, 2000, false, false);

            TokenProtocol protocol = new TokenProtocol(properties, network, publisher, new LamportClock());
            network.register(id, protocol);
            protocols.add(protocol);
            wantedForks.add(forks);
        }

        ForkUsageTracker tracker = new ForkUsageTracker();
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        List<Future<Integer>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < PHILOSOPHERS; i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    String id = "P" + (index + 1);
                    TokenProtocol protocol = protocols.get(index);
                    List<Integer> forks = wantedForks.get(index);
                    int meals = 0;
                    while (meals < MEALS_PER_PHILOSOPHER) {
                        if (!protocol.acquire(forks)) {
                            throw new AssertionError(id + " n'a pas obtenu les jetons (famine ou timeout)");
                        }
                        tracker.startMeal(id, forks);
                        Thread.sleep(2);
                        tracker.endMeal(id, forks);
                        protocol.release();
                        meals++;
                    }
                    return meals;
                }));
            }

            for (Future<Integer> future : futures) {
                assertThat(future.get(90, TimeUnit.SECONDS)).isEqualTo(MEALS_PER_PHILOSOPHER);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(tracker.violations())
                .as("une fourchette ne doit jamais etre utilisee par deux philosophes simultanement")
                .isEmpty();
        assertThat(tracker.mealsByPhilosopher())
                .as("chaque philosophe doit manger, sans famine")
                .hasSize(PHILOSOPHERS)
                .allSatisfy((id, count) -> assertThat(count).isEqualTo(MEALS_PER_PHILOSOPHER));
        assertThat(events).isNotEmpty();
    }

    /**
     * Verification de l'invariant d'exclusion mutuelle au moment ou un philosophe
     * commence a manger (il detient alors ses deux jetons).
     */
    private static final class ForkUsageTracker {

        private final Map<Integer, String> holders = new ConcurrentHashMap<>();
        private final List<String> violations = new CopyOnWriteArrayList<>();
        private final Map<String, Integer> meals = new ConcurrentHashMap<>();

        void startMeal(String philosopherId, List<Integer> forks) {
            for (Integer fork : forks) {
                String previous = holders.putIfAbsent(fork, philosopherId);
                if (previous != null && !previous.equals(philosopherId)) {
                    violations.add("fourchette " + fork + " detenue par " + previous
                            + " et par " + philosopherId);
                }
            }
            meals.merge(philosopherId, 1, Integer::sum);
        }

        void endMeal(String philosopherId, List<Integer> forks) {
            for (Integer fork : forks) {
                holders.remove(fork, philosopherId);
            }
        }

        List<String> violations() {
            return List.copyOf(violations);
        }

        Map<String, Integer> mealsByPhilosopher() {
            return Map.copyOf(meals);
        }
    }
}
