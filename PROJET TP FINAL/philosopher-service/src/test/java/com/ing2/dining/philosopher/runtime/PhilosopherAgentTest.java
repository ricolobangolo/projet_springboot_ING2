package com.ing2.dining.philosopher.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.clock.LamportClock;
import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.event.EventPublisher;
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
    @DisplayName("le demarrage et l'arret sont idempotents")
    void startAndStopAreIdempotent() {
        PhilosopherAgent agent = new PhilosopherAgent(
                properties(EatingMode.NAIVE, false), publisher, new LamportClock(), List.of(new NaiveStrategy()));

        agent.start();
        agent.start();
        assertThat(agent.isRunning()).isTrue();

        agent.stop();
        agent.stop();
        assertThat(agent.isRunning()).isFalse();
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
