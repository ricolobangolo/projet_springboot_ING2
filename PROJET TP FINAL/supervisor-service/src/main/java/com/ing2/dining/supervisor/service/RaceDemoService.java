package com.ing2.dining.supervisor.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Service;

import com.ing2.dining.common.domain.ForkResponse;
import com.ing2.dining.supervisor.service.ForkRegistry.Stats;

/**
 * Scenario de demonstration de la condition de course (section 3.1).
 *
 * <p>Plusieurs philosophes tentent simultanement d'obtenir les memes fourchettes puis de
 * les rendre, en boucle. En mode non verrouille, la fenetre entre la verification et la
 * reservation permet des doubles attributions. En mode verrouille, le compteur de
 * violations reste a zero, quel que soit le niveau de concurrence.
 */
@Service
public class RaceDemoService {

    public static final int MAX_PHILOSOPHERS = 64;
    public static final int MAX_ROUNDS = 1_000;
    public static final long MAX_ATTEMPTS = 25_000;

    private final ForkRegistry registry;

    public RaceDemoService(ForkRegistry registry) {
        this.registry = registry;
    }

    public DemoResult run(int philosophers, int rounds, boolean locked, List<Integer> forkIds) {
        if (philosophers <= 0 || philosophers > MAX_PHILOSOPHERS) {
            throw new IllegalArgumentException(
                    "philosophers doit etre compris entre 1 et " + MAX_PHILOSOPHERS);
        }
        if (rounds <= 0 || rounds > MAX_ROUNDS) {
            throw new IllegalArgumentException("rounds doit etre compris entre 1 et " + MAX_ROUNDS);
        }
        long attempts = (long) philosophers * rounds;
        if (attempts > MAX_ATTEMPTS) {
            throw new IllegalArgumentException(
                    "le scenario est limite a " + MAX_ATTEMPTS + " acquisitions au total");
        }
        List<Integer> wanted = (forkIds == null || forkIds.isEmpty())
                ? List.of(1, 2)
                : List.copyOf(forkIds);

        registry.setLocked(locked);
        long violationsBefore = registry.stats().violations();
        long start = System.nanoTime();

        CountDownLatch ready = new CountDownLatch(philosophers);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(philosophers);
        AtomicLong granted = new AtomicLong();
        AtomicLong denied = new AtomicLong();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int p = 0; p < philosophers; p++) {
                String id = "P" + (p + 1);
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                        for (int r = 0; r < rounds; r++) {
                            ForkResponse response = registry.acquire(id, wanted);
                            if (response.granted()) {
                                granted.incrementAndGet();
                                registry.release(id, wanted);
                            } else {
                                denied.incrementAndGet();
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        finished.countDown();
                    }
                });
            }

            await(ready, "les philosophes ne sont pas prets a temps");
            go.countDown();
            await(finished, "le scenario de course n'a pas termine a temps");
        }

        long durationMs = (System.nanoTime() - start) / 1_000_000;
        Stats stats = registry.stats();
        long newViolations = stats.violations() - violationsBefore;

        List<String> details = new ArrayList<>();
        details.add("Fourchettes demandees : " + wanted);
        details.add("Mode : " + (locked ? "VERROUILLE" : "NON VERROUILLE"));
        details.add("Doubles attributions detectees : " + newViolations);

        return new DemoResult(philosophers, rounds, locked, granted.get(), denied.get(),
                newViolations, durationMs, details);
    }

    private static void await(CountDownLatch latch, String message) {
        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException(message);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(message, e);
        }
    }

    /**
     * Resultat d'un scenario de concurrence.
     *
     * @param philosophers    nombre de philosophes concurrents
     * @param rounds          nombre d'iterations par philosophe
     * @param locked          mode utilise
     * @param granted         acquisitions reussies
     * @param denied          acquisitions refusees
     * @param violations      doubles attributions detectees
     * @param durationMs      duree totale
     * @param details         commentaires lisibles
     */
    public record DemoResult(int philosophers, int rounds, boolean locked, long granted, long denied,
                             long violations, long durationMs, List<String> details) {

        public DemoResult {
            details = details == null ? List.of() : List.copyOf(details);
        }

        public String verdict() {
            if (locked) {
                return violations == 0
                        ? "OK : section critique atomique, aucune double attribution"
                        : "INATTENDU : violation en mode verrouille";
            }
            return violations > 0
                    ? "FAILLE CONFIRMEE : la version naive autorise des doubles attributions"
                    : "Course non observee sur ce tirage (augmenter rounds ou unsafe-delay-micros)";
        }
    }
}
