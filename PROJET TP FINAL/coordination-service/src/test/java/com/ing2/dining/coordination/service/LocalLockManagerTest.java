package com.ing2.dining.coordination.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.lock.LockReleaseRequest;
import com.ing2.dining.common.lock.LockRenewalRequest;
import com.ing2.dining.common.lock.LockRequest;
import com.ing2.dining.common.lock.LockResponse;
import com.ing2.dining.coordination.config.CoordinationProperties;

class LocalLockManagerTest {

    private LocalLockManager manager;

    @BeforeEach
    void setUp() {
        manager = new LocalLockManager(new CoordinationProperties(
                "local", "localhost:2181", "test", 100, 1, 30_000, 1_000));
    }

    private static LockRequest request(String owner, long timeoutMs, long leaseMs) {
        return new LockRequest(owner, timeoutMs, leaseMs);
    }

    @Test
    @DisplayName("un verrou libre est attribue avec un bail")
    void acquiresFreeLock() {
        LockResponse response = manager.acquire("fork-1", request("P1", 1000, 30_000));

        assertThat(response.granted()).isTrue();
        assertThat(response.leaseId()).isNotBlank();
        assertThat(manager.locks()).singleElement()
                .satisfies(state -> assertThat(state.ownerId()).isEqualTo("P1"));
    }

    @Test
    @DisplayName("un verrou deja detenu est refuse apres le timeout")
    void deniesHeldLock() {
        manager.acquire("fork-1", request("P1", 1000, 30_000));

        LockResponse second = manager.acquire("fork-1", request("P2", 100, 30_000));

        assertThat(second.granted()).isFalse();
        assertThat(second.leaseId()).isNull();
    }

    @Test
    @DisplayName("seul le detenteur avec le bon bail peut liberer")
    void releaseRequiresMatchingLease() {
        LockResponse acquired = manager.acquire("fork-1", request("P1", 1000, 30_000));

        assertThat(manager.release("fork-1", new LockReleaseRequest("P1", "mauvais-bail"))).isFalse();
        assertThat(manager.release("fork-1", new LockReleaseRequest("P2", acquired.leaseId()))).isFalse();
        assertThat(manager.release("fork-1", new LockReleaseRequest("P1", acquired.leaseId()))).isTrue();
        assertThat(manager.locks()).isEmpty();
    }

    @Test
    @DisplayName("un bail expire rend le verrou disponible")
    void expiredLeaseFreesLock() throws InterruptedException {
        manager.acquire("fork-1", request("P1", 1000, 50));

        Thread.sleep(100);
        manager.expireLeases();

        LockResponse response = manager.acquire("fork-1", request("P2", 1000, 30_000));
        assertThat(response.granted()).isTrue();
    }

    @Test
    @DisplayName("un renouvellement valide prolonge le bail et exige son proprietaire")
    void renewalExtendsLeaseAndChecksOwner() throws InterruptedException {
        LockResponse acquired = manager.acquire("fork-1", request("P1", 1000, 50));

        assertThat(manager.renew("fork-1",
                new LockRenewalRequest("P2", acquired.leaseId(), 1_000))).isFalse();
        assertThat(manager.renew("fork-1",
                new LockRenewalRequest("P1", acquired.leaseId(), 1_000))).isTrue();

        Thread.sleep(100);
        manager.expireLeases();

        assertThat(manager.locks()).singleElement()
                .satisfies(state -> assertThat(state.ownerId()).isEqualTo("P1"));
        assertThat(manager.release("fork-1",
                new LockReleaseRequest("P1", acquired.leaseId()))).isTrue();
    }

    @Test
    @DisplayName("deux demandeurs concurrents ne peuvent pas obtenir le meme verrou")
    void mutualExclusionUnderContention() throws InterruptedException {
        int contenders = 8;
        AtomicInteger granted = new AtomicInteger();
        AtomicInteger activeHolders = new AtomicInteger();
        AtomicInteger maximumActiveHolders = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch firstAcquired = new CountDownLatch(1);
        CountDownLatch allowRelease = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(contenders);

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < contenders; i++) {
                String owner = "P" + (i + 1);
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await(5, TimeUnit.SECONDS);
                        LockResponse response = manager.acquire("fork-1", request(owner, 300, 30_000));
                        if (response.granted()) {
                            granted.incrementAndGet();
                            int active = activeHolders.incrementAndGet();
                            maximumActiveHolders.accumulateAndGet(active, Math::max);
                            firstAcquired.countDown();
                            try {
                                allowRelease.await(2, TimeUnit.SECONDS);
                            } finally {
                                activeHolders.decrementAndGet();
                                manager.release("fork-1",
                                        new LockReleaseRequest(owner, response.leaseId()));
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(firstAcquired.await(5, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(400);
            allowRelease.countDown();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        }

        // Le titulaire garde son bail pendant que les autres attendent ou expirent.
        assertThat(granted.get()).isBetween(1, contenders);
        assertThat(maximumActiveHolders.get()).isEqualTo(1);
        assertThat(manager.locks()).isEmpty();
    }

    @Test
    @DisplayName("l'etat expose le backend local")
    void exposesBackend() {
        assertThat(manager.backend()).isEqualTo("local");
        assertThat(manager.locks()).isEqualTo(List.of());
    }
}
