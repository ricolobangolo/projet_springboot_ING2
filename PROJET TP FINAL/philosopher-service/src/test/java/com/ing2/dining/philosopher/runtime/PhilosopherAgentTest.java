package com.ing2.dining.philosopher.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.clock.LamportClock;
import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.event.EventPublisher;
import com.ing2.dining.philosopher.strategy.EatingStrategy;
import com.ing2.dining.philosopher.strategy.NaiveStrategy;
import com.ing2.dining.philosopher.support.Await;

class PhilosopherAgentTest {

    private final List<PhilosopherEvent> events = new CopyOnWriteArrayList<>();
    private final EventPublisher publisher = events::add;

    private static PhilosopherProperties properties(EatingMode mode, boolean autoStart) {
        return new PhilosopherProperties(
                "P1", mode, 5, List.of(),
                "http://localhost:8081", "http://localhost:8082", "http://localhost:8083",
                Map.of(),
                5, 10, 5, 10, 5, 2000, 1, 5, 500, 1000, autoStart, false);
    }

    @Test
    @DisplayName("la boucle pense, signale sa faim, mange et recommence")
    void runsLifecycle() {
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), publisher, new LamportClock(), List.of(new NaiveStrategy()));

        agent.start();
        Await.until(() -> agent.status().meals() >= 2, 5000);
        agent.stop();
        Await.until(() -> !agent.isRunning(), 2000);

        assertThat(events).extracting(PhilosopherEvent::type)
                .contains(EventType.HUNGRY, EventType.EATING, EventType.DONE);
        assertThat(agent.status().meals()).isGreaterThanOrEqualTo(2);
        assertThat(agent.status().averageWaitMs()).isGreaterThanOrEqualTo(0.0);
        assertThat(agent.status().lamportClock()).isPositive();
    }

    @Test
    @DisplayName("un bail perdu interrompt le repas avant de poursuivre")
    void lostLeasePreventsMeal() {
        AtomicInteger releases = new AtomicInteger();
        List<String> order = new CopyOnWriteArrayList<>();
        EventPublisher orderedPublisher = event -> {
            events.add(event);
            order.add(event.type().name());
        };
        EatingStrategy expiredLease = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                return true;
            }

            @Override
            public boolean maintainsOwnership(List<Integer> forks) {
                return false;
            }

            @Override
            public void release(List<Integer> forks) {
                releases.incrementAndGet();
                order.add("RELEASE");
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), orderedPublisher, new LamportClock(), List.of(expiredLease));

        agent.start();
        try {
            Await.until(() -> order.contains(EventType.ERROR.name()) && order.contains("RELEASE"), 2000);

            assertThat(events).extracting(PhilosopherEvent::type)
                    .contains(EventType.ERROR)
                    .doesNotContain(EventType.EATING);
            assertThat(releases.get()).isPositive();
            assertThat(agent.status().meals()).isZero();
            List<String> observedOrder = List.copyOf(order);
            int errorIndex = observedOrder.indexOf(EventType.ERROR.name());
            int thinkingIndex = observedOrder.subList(errorIndex + 1, observedOrder.size())
                    .indexOf(EventType.THINKING.name());
            assertThat(thinkingIndex).isGreaterThanOrEqualTo(0);
            assertThat(errorIndex + 1 + thinkingIndex).isLessThan(observedOrder.indexOf("RELEASE"));
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("publie THINKING apres un refus de fourchettes")
    void publishesThinkingAfterForkDenial() {
        List<String> order = new CopyOnWriteArrayList<>();
        AtomicReference<PhilosopherAgent> agentReference = new AtomicReference<>();
        AtomicBoolean denied = new AtomicBoolean();
        EventPublisher stoppingPublisher = event -> {
            events.add(event);
            order.add(event.type().name());
            if (event.type() == EventType.FORK_DENIED) {
                denied.set(true);
            } else if (denied.get() && event.type() == EventType.THINKING) {
                agentReference.get().stop();
            }
        };
        EatingStrategy refusingStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                return false;
            }

            @Override
            public void release(List<Integer> forks) {
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), stoppingPublisher,
                new LamportClock(), List.of(refusingStrategy));
        agentReference.set(agent);

        agent.start();
        try {
            Await.until(() -> denied.get() && order.size() >= order.indexOf(EventType.FORK_DENIED.name()) + 2, 2000);

            int deniedIndex = order.indexOf(EventType.FORK_DENIED.name());
            assertThat(order.get(deniedIndex + 1)).isEqualTo(EventType.THINKING.name());
            PhilosopherEvent transition = events.get(deniedIndex + 1);
            assertThat(transition.details()).isEqualTo("attente avant nouvelle demande apres refus");
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("libere les ressources partielles si l'acquisition est interrompue")
    void releasesPartialAcquisitionWhenInterrupted() throws InterruptedException {
        CountDownLatch enteredAcquire = new CountDownLatch(1);
        AtomicBoolean resourceHeld = new AtomicBoolean();
        AtomicBoolean releasedWithoutInterrupt = new AtomicBoolean();
        AtomicInteger releases = new AtomicInteger();
        EatingStrategy interruptibleStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) throws InterruptedException {
                resourceHeld.set(true);
                enteredAcquire.countDown();
                new CountDownLatch(1).await();
                return true;
            }

            @Override
            public void release(List<Integer> forks) {
                releasedWithoutInterrupt.set(!Thread.currentThread().isInterrupted());
                if (resourceHeld.getAndSet(false)) {
                    releases.incrementAndGet();
                }
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), publisher,
                new LamportClock(), List.of(interruptibleStrategy));

        agent.start();
        try {
            assertThat(enteredAcquire.await(2, TimeUnit.SECONDS)).isTrue();
            agent.stop();
            Await.until(() -> releases.get() == 1 && !resourceHeld.get(), 2000);

            assertThat(releases.get()).isEqualTo(1);
            assertThat(resourceHeld.get()).isFalse();
            assertThat(releasedWithoutInterrupt.get()).isTrue();
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("libere les fourchettes si acquire retourne apres un arret interrompu")
    void releasesAfterInterruptedAcquireReturnsWithInterruptFlag() throws InterruptedException {
        CountDownLatch enteredAcquire = new CountDownLatch(1);
        CountDownLatch enteredRelease = new CountDownLatch(1);
        CountDownLatch finishRelease = new CountDownLatch(1);
        AtomicBoolean resourceHeld = new AtomicBoolean();
        AtomicBoolean releasedWithoutInterrupt = new AtomicBoolean();
        AtomicBoolean interruptedDuringRelease = new AtomicBoolean();
        AtomicInteger releases = new AtomicInteger();
        EatingStrategy interruptibleStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                resourceHeld.set(true);
                enteredAcquire.countDown();
                try {
                    new CountDownLatch(1).await();
                    return true;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return true;
                }
            }

            @Override
            public void release(List<Integer> forks) {
                releasedWithoutInterrupt.set(!Thread.currentThread().isInterrupted());
                enteredRelease.countDown();
                try {
                    finishRelease.await();
                } catch (InterruptedException e) {
                    interruptedDuringRelease.set(true);
                    Thread.currentThread().interrupt();
                } finally {
                    resourceHeld.set(false);
                    releases.incrementAndGet();
                }
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), publisher,
                new LamportClock(), List.of(interruptibleStrategy));

        agent.start();
        try {
            assertThat(enteredAcquire.await(2, TimeUnit.SECONDS)).isTrue();
            agent.stop();
            assertThat(enteredRelease.await(2, TimeUnit.SECONDS)).isTrue();
            agent.stop();
            finishRelease.countDown();
            Await.until(() -> releases.get() == 1 && !resourceHeld.get(), 2000);

            assertThat(releasedWithoutInterrupt.get()).isTrue();
            assertThat(interruptedDuringRelease.get()).isFalse();
            assertThat(agent.status().meals()).isZero();
            assertThat(events).extracting(PhilosopherEvent::type)
                    .doesNotContain(EventType.EATING)
                    .doesNotContain(EventType.DONE);
        } finally {
            agent.stop();
            finishRelease.countDown();
        }
    }

    @Test
    @DisplayName("une perte de bail pendant le repas ne compte pas le repas")
    void lostLeaseDuringMealDoesNotCountMeal() {
        AtomicInteger ownershipChecks = new AtomicInteger();
        AtomicInteger releases = new AtomicInteger();
        AtomicBoolean releasedWithoutInterrupt = new AtomicBoolean();
        List<String> order = new CopyOnWriteArrayList<>();
        AtomicReference<PhilosopherAgent> agentReference = new AtomicReference<>();
        EventPublisher stoppingPublisher = event -> {
            events.add(event);
            order.add(event.type().name());
            if (event.type() == EventType.ERROR) {
                agentReference.get().stop();
            }
        };
        EatingStrategy leaseExpiresDuringMeal = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                return true;
            }

            @Override
            public boolean maintainsOwnership(List<Integer> forks) {
                return ownershipChecks.getAndIncrement() == 0;
            }

            @Override
            public void release(List<Integer> forks) {
                releasedWithoutInterrupt.set(!Thread.currentThread().isInterrupted());
                releases.incrementAndGet();
                order.add("RELEASE");
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), stoppingPublisher,
                new LamportClock(), List.of(leaseExpiresDuringMeal));
        agentReference.set(agent);

        agent.start();
        try {
            Await.until(() -> order.contains("RELEASE"), 2000);

            List<String> observedOrder = List.copyOf(order);
            int eatingIndex = observedOrder.indexOf(EventType.EATING.name());
            int errorIndex = observedOrder.subList(eatingIndex + 1, observedOrder.size())
                    .indexOf(EventType.ERROR.name());
            int thinkingIndex = observedOrder.subList(eatingIndex + 1, observedOrder.size())
                    .indexOf(EventType.THINKING.name());
            int releaseIndex = observedOrder.indexOf("RELEASE");
            assertThat(eatingIndex).isGreaterThanOrEqualTo(0);
            assertThat(errorIndex).isGreaterThanOrEqualTo(0);
            assertThat(thinkingIndex).isGreaterThan(errorIndex);
            assertThat(eatingIndex + 1 + thinkingIndex).isLessThan(releaseIndex);
            assertThat(releases.get()).isEqualTo(1);
            assertThat(releasedWithoutInterrupt.get()).isTrue();
            assertThat(agent.status().meals()).isZero();
            assertThat(events).extracting(PhilosopherEvent::type).doesNotContain(EventType.DONE);
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("publie DONE avant de rendre les fourchettes au philosophe suivant")
    void publishesDoneBeforeReleasingForks() {
        List<String> order = new CopyOnWriteArrayList<>();
        EventPublisher orderedPublisher = event -> {
            events.add(event);
            order.add(event.type().name());
        };
        EatingStrategy recordingStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                return true;
            }

            @Override
            public void release(List<Integer> forks) {
                order.add("RELEASE");
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), orderedPublisher,
                new LamportClock(), List.of(recordingStrategy));

        agent.start();
        try {
            Await.until(() -> order.contains(EventType.DONE.name()) && order.contains("RELEASE"), 2000);
            assertThat(order.indexOf(EventType.DONE.name())).isLessThan(order.indexOf("RELEASE"));
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("publie THINKING avant de rendre les fourchettes lors d'un arrêt en repas")
    void publishesThinkingBeforeReleaseWhenStoppedWhileEating() {
        List<String> order = new CopyOnWriteArrayList<>();
        AtomicBoolean releasedWithoutInterrupt = new AtomicBoolean();
        AtomicReference<PhilosopherAgent> agentReference = new AtomicReference<>();
        EventPublisher stoppingPublisher = event -> {
            events.add(event);
            order.add(event.type().name());
            if (event.type() == EventType.EATING) {
                agentReference.get().stop();
            }
        };
        EatingStrategy recordingStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                return true;
            }

            @Override
            public void release(List<Integer> forks) {
                releasedWithoutInterrupt.set(!Thread.currentThread().isInterrupted());
                order.add("RELEASE");
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), stoppingPublisher,
                new LamportClock(), List.of(recordingStrategy));
        agentReference.set(agent);

        agent.start();
        try {
            Await.until(() -> order.contains("RELEASE") && !agent.isRunning(), 2000);

            List<String> observedOrder = List.copyOf(order);
            int eatingIndex = observedOrder.indexOf(EventType.EATING.name());
            int thinkingIndex = observedOrder.subList(eatingIndex + 1, observedOrder.size())
                    .indexOf(EventType.THINKING.name());
            assertThat(thinkingIndex).isGreaterThanOrEqualTo(0);
            assertThat(eatingIndex + 1 + thinkingIndex).isLessThan(observedOrder.indexOf("RELEASE"));
            assertThat(releasedWithoutInterrupt.get()).isTrue();
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("un arrêt après DONE ne coupe pas la libération des fourchettes")
    void stopAfterDoneDoesNotInterruptRelease() {
        AtomicReference<PhilosopherAgent> agentReference = new AtomicReference<>();
        AtomicBoolean releasedWithoutInterrupt = new AtomicBoolean();
        List<String> order = new CopyOnWriteArrayList<>();
        EventPublisher stoppingPublisher = event -> {
            events.add(event);
            order.add(event.type().name());
            if (event.type() == EventType.DONE) {
                agentReference.get().stop();
            }
        };
        EatingStrategy recordingStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                return true;
            }

            @Override
            public void release(List<Integer> forks) {
                releasedWithoutInterrupt.set(!Thread.currentThread().isInterrupted());
                order.add("RELEASE");
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), stoppingPublisher,
                new LamportClock(), List.of(recordingStrategy));
        agentReference.set(agent);

        agent.start();
        try {
            Await.until(() -> order.contains(EventType.DONE.name()) && order.contains("RELEASE"), 2000);

            assertThat(order.indexOf(EventType.DONE.name())).isLessThan(order.indexOf("RELEASE"));
            assertThat(releasedWithoutInterrupt.get()).isTrue();
        } finally {
            agent.stop();
        }
    }

    @Test
    @DisplayName("un redemarrage differe attend la fin de l'ancienne boucle sans chevauchement")
    void restartWaitsForPreviousLoopToFinish() throws InterruptedException {
        CountDownLatch enteredAcquire = new CountDownLatch(1);
        CountDownLatch finishFirstAcquire = new CountDownLatch(1);
        CountDownLatch secondAcquireEntered = new CountDownLatch(1);
        CountDownLatch finishSecondAcquire = new CountDownLatch(1);
        AtomicInteger acquireCalls = new AtomicInteger();
        AtomicInteger activeAcquires = new AtomicInteger();
        AtomicInteger maxActiveAcquires = new AtomicInteger();
        EatingStrategy blockingStrategy = new EatingStrategy() {
            @Override
            public EatingMode mode() {
                return EatingMode.NAIVE;
            }

            @Override
            public boolean acquire(List<Integer> forks) {
                int active = activeAcquires.incrementAndGet();
                int call = acquireCalls.incrementAndGet();
                maxActiveAcquires.accumulateAndGet(active, Math::max);
                if (call == 1) {
                    enteredAcquire.countDown();
                } else {
                    secondAcquireEntered.countDown();
                }
                CountDownLatch completion = call == 1 ? finishFirstAcquire : finishSecondAcquire;
                try {
                    while (true) {
                        try {
                            completion.await();
                            return true;
                        } catch (InterruptedException ignored) {
                            // Simule un appel bloquant qui termine après la demande d'arret.
                        }
                    }
                } finally {
                    activeAcquires.decrementAndGet();
                }
            }

            @Override
            public void release(List<Integer> forks) {
            }
        };
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), publisher, new LamportClock(), List.of(blockingStrategy));

        agent.start();
        try {
            assertThat(enteredAcquire.await(2, TimeUnit.SECONDS)).isTrue();
            agent.stop();
            agent.start();
            assertThat(activeAcquires.get()).isEqualTo(1);
            assertThat(acquireCalls.get()).isEqualTo(1);
            assertThat(maxActiveAcquires.get()).isEqualTo(1);

            finishFirstAcquire.countDown();
            assertThat(secondAcquireEntered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(activeAcquires.get()).isEqualTo(1);
            assertThat(maxActiveAcquires.get()).isEqualTo(1);

            agent.stop();
            finishSecondAcquire.countDown();
            Await.until(() -> activeAcquires.get() == 0 && !agent.isRunning(), 2000);
            assertThat(acquireCalls.get()).isEqualTo(2);
            assertThat(agent.isRunning()).isFalse();
        } finally {
            agent.stop();
            finishFirstAcquire.countDown();
            finishSecondAcquire.countDown();
            Await.until(() -> activeAcquires.get() == 0, 2000);
        }
    }

    @Test
    @DisplayName("le changement de mode est pris en compte")
    void switchesMode() {
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), publisher, new LamportClock(), List.of(new NaiveStrategy()));

        agent.switchMode(EatingMode.NAIVE);
        assertThat(agent.currentMode()).isEqualTo(EatingMode.NAIVE);
        assertThat(agent.wantedForks()).containsExactly(1, 2);
    }
}
