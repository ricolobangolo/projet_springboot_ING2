package com.ing2.dining.monitor.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.monitor.config.MonitorProperties;
import com.ing2.dining.monitor.domain.DashboardSnapshot;
import com.ing2.dining.monitor.domain.PhilosopherView;

class DashboardServiceTest {

    private EventStore store;
    private DashboardService dashboard;

    @BeforeEach
    void setUp() {
        store = new EventStore(new MonitorProperties(100, 1000, 1000, 5000));
        dashboard = new DashboardService(store, new MonitorProperties(100, 1000, 1000, 5000));
    }

    private static PhilosopherEvent event(String id, String philosopherId, EventType type, long clock,
                                          List<Integer> forks, Instant when) {
        return new PhilosopherEvent(id, philosopherId, type, clock, when, forks, "");
    }

    @Test
    @DisplayName("l'etat du philosophe est reconstruit a partir de son historique")
    void reconstructsState() {
        Instant t0 = Instant.now().minusSeconds(10);
        store.record(event("1", "P1", EventType.HUNGRY, 1, List.of(), t0));
        store.record(event("2", "P1", EventType.EATING, 2, List.of(1, 2), t0.plusMillis(500)));
        store.record(event("3", "P1", EventType.DONE, 3, List.of(), t0.plusSeconds(2)));
        store.record(event("4", "P1", EventType.HUNGRY, 4, List.of(), t0.plusSeconds(3)));

        DashboardSnapshot snapshot = dashboard.snapshot();
        PhilosopherView view = snapshot.philosophers().get(0);

        assertThat(view.state()).isEqualTo("HUNGRY");
        assertThat(view.meals()).isEqualTo(1);
        assertThat(view.lamportClock()).isEqualTo(4);
        assertThat(view.averageWaitMs()).isEqualTo(500.0);
        assertThat(snapshot.totalMeals()).isEqualTo(1);
        assertThat(snapshot.waiting()).isEqualTo(1);
    }

    @Test
    @DisplayName("un evenement arrive en retard ne fait pas regresser l'etat reconstruit")
    void delayedEventIsReplayedBySourceTimestamp() {
        Instant t0 = Instant.now().minusSeconds(5);
        store.record(event("done", "P1", EventType.DONE, 3, List.of(), t0.plusSeconds(2)));
        store.record(event("hungry", "P1", EventType.HUNGRY, 1, List.of(), t0));
        store.record(event("eating", "P1", EventType.EATING, 2, List.of(1, 2), t0.plusSeconds(1)));

        PhilosopherView view = dashboard.snapshot().philosophers().get(0);

        assertThat(view.state()).isEqualTo("THINKING");
        assertThat(view.meals()).isEqualTo(1);
        assertThat(view.forksHeld()).isEmpty();
        assertThat(view.averageWaitMs()).isEqualTo(1000.0);
    }

    @Test
    @DisplayName("une attente superieure au seuil est signalee comme famine")
    void detectsStarvation() {
        Instant old = Instant.now().minusSeconds(30);
        store.record(event("1", "P1", EventType.HUNGRY, 1, List.of(), old));

        DashboardSnapshot snapshot = dashboard.snapshot();

        assertThat(snapshot.starved()).containsExactly("P1");
        assertThat(snapshot.philosophers().get(0).starved()).isTrue();
    }

    @Test
    @DisplayName("les fourchettes detenues sont suivies entre acquisition et liberation")
    void tracksHeldForks() {
        store.record(event("1", "P1", EventType.EATING, 1, List.of(1, 2), Instant.now()));
        assertThat(dashboard.snapshot().philosophers().get(0).forksHeld()).containsExactly(1, 2);
        store.record(event("2", "P1", EventType.DONE, 2, List.of(), Instant.now()));
        assertThat(dashboard.snapshot().philosophers().get(0).forksHeld()).isEmpty();

        store.record(event("3", "P1", EventType.FORK_ACQUIRED, 3, List.of(1, 2), Instant.now()));
        store.record(event("4", "P1", EventType.FORK_RELEASED, 4, List.of(1), Instant.now()));

        PhilosopherView view = dashboard.snapshot().philosophers().get(0);

        assertThat(view.forksHeld()).containsExactly(2);
    }

    @Test
    @DisplayName("une fourchette detenue par deux philosophes est detectee comme violation")
    void detectsMutualExclusionViolation() {
        store.record(event("1", "P1", EventType.EATING, 1, List.of(1, 2), Instant.now()));
        store.record(event("2", "P2", EventType.EATING, 1, List.of(1, 3), Instant.now()));

        DashboardSnapshot snapshot = dashboard.snapshot();

        assertThat(snapshot.forkConflicts()).hasSize(1);
        assertThat(snapshot.forkConflicts().get(0).forkId()).isEqualTo(1);
        assertThat(snapshot.forkConflicts().get(0).firstHolder()).isEqualTo("P1");
        assertThat(snapshot.forkConflicts().get(0).secondHolder()).isEqualTo("P2");
    }

    @Test
    @DisplayName("les refus sont comptabilises dans l'instantane")
    void countsDenials() {
        store.record(event("1", "P1", EventType.FORK_DENIED, 1, List.of(2), Instant.now()));
        store.record(event("2", "P2", EventType.LOCK_DENIED, 1, List.of(), Instant.now()));

        assertThat(dashboard.snapshot().totalDenials()).isEqualTo(2);
    }
}
