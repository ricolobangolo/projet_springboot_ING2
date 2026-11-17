package com.ing2.dining.supervisor.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.domain.ForkResponse;
import com.ing2.dining.supervisor.config.SupervisorProperties;

class ForkRegistryTest {

    private static final List<Integer> TWO_FORKS = List.of(1, 2);

    @Test
    @DisplayName("un philosophe obtient une fourchette libre")
    void acquiresFreeFork() {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 0));

        ForkResponse response = registry.acquire("P1", List.of(1));

        assertThat(response.granted()).isTrue();
        assertThat(response.forkIds()).containsExactly(1);
        assertThat(registry.snapshot()).filteredOn(f -> f.forkId() == 1)
                .singleElement()
                .satisfies(f -> {
                    assertThat(f.available()).isFalse();
                    assertThat(f.holderId()).isEqualTo("P1");
                });
    }

    @Test
    @DisplayName("en mode verrouille, une fourchette deja detenue est refusee")
    void lockedModeDeniesTakenFork() {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 0));

        assertThat(registry.acquire("P1", List.of(1)).granted()).isTrue();
        ForkResponse second = registry.acquire("P2", List.of(1));

        assertThat(second.granted()).isFalse();
        assertThat(second.deniedFork()).isEqualTo(1);
        assertThat(registry.stats().violations()).isZero();
    }

    @Test
    @DisplayName("une acquisition des deux fourchettes est refusee en bloc si une seule est prise")
    void acquireBothIsAllOrNothing() {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 0));
        registry.acquire("P2", List.of(2));

        ForkResponse response = registry.acquire("P1", TWO_FORKS);

        assertThat(response.granted()).isFalse();
        assertThat(registry.snapshot()).filteredOn(f -> f.forkId() == 1)
                .singleElement()
                .satisfies(f -> assertThat(f.available()).isTrue());
    }

    @Test
    @DisplayName("un philosophe ne peut pas liberer la fourchette d'un autre")
    void cannotReleaseForkOfAnother() {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 0));
        registry.acquire("P1", List.of(1));

        registry.release("P2", List.of(1));

        assertThat(registry.snapshot()).filteredOn(f -> f.forkId() == 1)
                .singleElement()
                .satisfies(f -> assertThat(f.holderId()).isEqualTo("P1"));
    }

    @Test
    @DisplayName("section 3.2 : en mode verrouille, aucune double attribution sous forte concurrence")
    void lockedModeIsAtomic() throws InterruptedException {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 2000));

        RaceOutcome outcome = race(registry, true, 16, 150);

        assertThat(outcome.violations()).isZero();
        assertThat(registry.stats().locked()).isTrue();
        assertThat(outcome.completed()).isTrue();
    }

    @Test
    @DisplayName("section 3.1 : sans verrou, des doubles attributions apparaissent")
    void unsafeModeAllowsDoubleAllocation() throws InterruptedException {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, false, 2000));

        long violations = 0;
        for (int attempt = 0; attempt < 3 && violations == 0; attempt++) {
            registry.reset();
            violations += race(registry, false, 16, 100).violations();
        }

        assertThat(violations)
                .as("la version naive doit produire au moins une double attribution")
                .isPositive();
    }

    @Test
    @DisplayName("apres liberation, la fourchette redevient disponible")
    void releaseMakesForkAvailableAgain() {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 0));
        registry.acquire("P1", List.of(1));

        registry.release("P1", List.of(1));

        assertThat(registry.acquire("P2", List.of(1)).granted()).isTrue();
    }

    @Test
    @DisplayName("section 2 : interblocage naive - P1 tient F1 et attend F2, P2 tient F2 et attend F1")
    void naiveSingleForkAcquisitionCanDeadlock() {
        ForkRegistry registry = new ForkRegistry(new SupervisorProperties(5, true, 0));

        // P1 acquiert F1 (premiere fourchette)
        ForkResponse p1First = registry.acquire("P1", List.of(1));
        assertThat(p1First.granted()).isTrue();

        // P2 acquiert F2 (premiere fourchette)
        ForkResponse p2First = registry.acquire("P2", List.of(2));
        assertThat(p2First.granted()).isTrue();

        // P1 demande F2 (seconde fourchette) -> REFUSE car P2 la detient
        ForkResponse p1Second = registry.acquire("P1", List.of(2));
        assertThat(p1Second.granted()).isFalse();
        assertThat(p1Second.deniedFork()).isEqualTo(2);

        // P2 demande F1 (seconde fourchette) -> REFUSE car P1 la detient
        ForkResponse p2Second = registry.acquire("P2", List.of(1));
        assertThat(p2Second.granted()).isFalse();
        assertThat(p2Second.deniedFork()).isEqualTo(1);

        // Interblocage : P1 tient F1 et attend F2, P2 tient F2 et attend F1
        // C'est la faille de la section 2 que le mode SUPERVISED_NAIVE reproduit
        assertThat(registry.snapshot())
                .filteredOn(f -> f.forkId() == 1)
                .singleElement()
                .satisfies(f -> assertThat(f.holderId()).isEqualTo("P1"));
        assertThat(registry.snapshot())
                .filteredOn(f -> f.forkId() == 2)
                .singleElement()
                .satisfies(f -> assertThat(f.holderId()).isEqualTo("P2"));
    }

    private static RaceOutcome race(ForkRegistry registry, boolean locked, int philosophers, int rounds)
            throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(philosophers);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(philosophers);
        AtomicLong granted = new AtomicLong();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int p = 0; p < philosophers; p++) {
                String id = "P" + (p + 1);
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await(5, TimeUnit.SECONDS);
                        for (int r = 0; r < rounds; r++) {
                            ForkResponse response = locked
                                    ? registry.acquireLocked(id, TWO_FORKS)
                                    : registry.acquireUnsafe(id, TWO_FORKS);
                            if (response.granted()) {
                                granted.incrementAndGet();
                                registry.release(id, TWO_FORKS);
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            boolean completed = done.await(60, TimeUnit.SECONDS);
            return new RaceOutcome(completed, granted.get(), registry.stats().violations());
        }
    }

    private record RaceOutcome(boolean completed, long granted, long violations) {
    }
}
