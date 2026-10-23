package com.ing2.dining.common.clock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LamportClockTest {

    @Test
    @DisplayName("tick() incremente strictement l'horloge")
    void tickIncrements() {
        LamportClock clock = new LamportClock();

        assertThat(clock.value()).isZero();
        assertThat(clock.tick()).isEqualTo(1L);
        assertThat(clock.tick()).isEqualTo(2L);
        assertThat(clock.value()).isEqualTo(2L);
    }

    @Test
    @DisplayName("update() applique max(local, remote) + 1")
    void updateAppliesMaxPlusOne() {
        LamportClock clock = new LamportClock(3L);

        assertThat(clock.update(10L)).isEqualTo(11L);
        assertThat(clock.update(2L)).isEqualTo(12L);
    }

    @Test
    @DisplayName("l'ordre causal est respecte entre deux horloges qui echangent un message")
    void causalOrderIsPreserved() {
        LamportClock a = new LamportClock();
        LamportClock b = new LamportClock();

        long sentAt = a.tick();
        long receivedAt = b.update(sentAt);

        assertThat(receivedAt).isGreaterThan(sentAt);
    }

    @Test
    @DisplayName("tick() est atomique sous concurrence")
    void tickIsThreadSafe() throws InterruptedException {
        int threads = 8;
        int perThread = 5_000;
        LamportClock clock = new LamportClock();
        AtomicLong errors = new AtomicLong();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int t = 0; t < threads; t++) {
                pool.submit(() -> {
                    try {
                        start.await(5, TimeUnit.SECONDS);
                        for (int i = 0; i < perThread; i++) {
                            clock.tick();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        errors.incrementAndGet();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(errors).hasValue(0L);
        assertThat(clock.value()).isEqualTo((long) threads * perThread);
    }
}
