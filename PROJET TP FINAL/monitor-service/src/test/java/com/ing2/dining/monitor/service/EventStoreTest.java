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

class EventStoreTest {

    private EventStore store;

    @BeforeEach
    void setUp() {
        store = new EventStore(new MonitorProperties(10, 100, 1000, 5000));
    }

    private static PhilosopherEvent event(String id, String philosopherId, EventType type, long clock) {
        return new PhilosopherEvent(id, philosopherId, type, clock, Instant.now(), List.of(), "");
    }

    @Test
    @DisplayName("les evenements sont conserves par philosophe et globalement")
    void recordsEvents() {
        store.record(event("e1", "P1", EventType.HUNGRY, 1));
        store.record(event("e2", "P1", EventType.EATING, 2));
        store.record(event("e3", "P2", EventType.HUNGRY, 1));

        assertThat(store.philosophers()).containsExactlyInAnyOrder("P1", "P2");
        assertThat(store.history("P1")).hasSize(2);
        assertThat(store.all(0)).hasSize(3);
        assertThat(store.totalReceived()).isEqualTo(3);
    }

    @Test
    @DisplayName("une retransmission du meme evenement est ignoree (idempotence)")
    void ignoresDuplicates() {
        PhilosopherEvent e = event("e1", "P1", EventType.HUNGRY, 1);

        assertThat(store.record(e)).isTrue();
        assertThat(store.record(e)).isFalse();

        assertThat(store.history("P1")).hasSize(1);
        assertThat(store.duplicates()).isEqualTo(1);
        assertThat(store.totalReceived()).isEqualTo(2);
    }

    @Test
    @DisplayName("l'historique par philosophe est borne")
    void historyIsBounded() {
        for (int i = 0; i < 25; i++) {
            store.record(event("e" + i, "P1", EventType.THINKING, i));
        }

        assertThat(store.history("P1")).hasSize(10);
        assertThat(store.history("P1").get(0).eventId()).isEqualTo("e15");
    }

    @Test
    @DisplayName("all(limit) retourne les derniers evenements")
    void allRespectsLimit() {
        for (int i = 0; i < 5; i++) {
            store.record(event("e" + i, "P1", EventType.THINKING, i));
        }

        assertThat(store.all(2)).extracting(PhilosopherEvent::eventId).containsExactly("e3", "e4");
    }
}
