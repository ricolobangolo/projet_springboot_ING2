package com.ing2.dining.philosopher.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ing2.dining.common.clock.LamportClock;
import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.common.protocol.TokenRequest;
import com.ing2.dining.common.protocol.TokenTransfer;
import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.event.EventPublisher;

class TokenProtocolTest {

    private final PeerClient peerClient = mock(PeerClient.class);
    private final List<PhilosopherEvent> events = new CopyOnWriteArrayList<>();
    private final EventPublisher publisher = events::add;
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private static PhilosopherProperties properties(String id, List<Integer> forks, long timeoutMs, int attempts) {
        return new PhilosopherProperties(
                id, EatingMode.TOKEN, 5, forks,
                "http://monitor", "http://supervisor", "http://coordination",
                Map.of("P2", "http://p2", "P3", "http://p3", "P4", "http://p4", "P5", "http://p5"),
                10, 20, 10, 20, 10,
                timeoutMs, attempts, 10, 500, 2000, false, false);
    }

    @Test
    @DisplayName("le philosophe obtient ses deux jetons et les restitue apres le repas")
    void acquiresAndReturnsTokens() throws Exception {
        when(peerClient.sendTransfer(anyString(), any())).thenReturn(true);
        TokenProtocol protocol = new TokenProtocol(
                properties("P1", List.of(1, 2), 5000, 3), peerClient, publisher, new LamportClock());

        Future<Boolean> acquisition = pool.submit(() -> protocol.acquire(List.of(1, 2)));
        com.ing2.dining.philosopher.support.Await.until(
                () -> protocol.view().activeRequestId() != null, 2000);

        // P1 possede deja F1 ; P2 lui transfere F2.
        assertThat(protocol.receiveTransfer(
                new TokenTransfer("t-2", 2, "P2", "P1", 5, Instant.now()))).isTrue();

        assertThat(acquisition.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(protocol.hasToken(1)).isTrue();
        assertThat(protocol.hasToken(2)).isTrue();
        assertThat(protocol.isEating()).isTrue();

        protocol.release();

        verify(peerClient).sendTransfer(eq("P2"), argThat(t -> t.forkId() == 2 && t.toId().equals("P2")));
        assertThat(protocol.isEating()).isFalse();
        assertThat(protocol.hasToken(2)).isFalse();
    }

    @Test
    @DisplayName("un jeton detenu mais non utilise est cede a une demande plus ancienne (anti-interblocage)")
    void preemptsTokenForOlderRequest() throws Exception {
        when(peerClient.sendTransfer(anyString(), any())).thenReturn(true);
        // Trois jetons demandes : le philosophe reste en attente apres avoir recu F2.
        TokenProtocol protocol = new TokenProtocol(
                properties("P1", List.of(1, 2, 3), 5000, 1), peerClient, publisher, new LamportClock());

        Future<Boolean> acquisition = pool.submit(() -> protocol.acquire(List.of(1, 2, 3)));
        com.ing2.dining.philosopher.support.Await.until(
                () -> protocol.view().activeRequestId() != null, 2000);

        protocol.receiveTransfer(new TokenTransfer("t-2", 2, "P2", "P1", 5, Instant.now()));
        assertThat(protocol.hasToken(2)).isTrue();

        // Demande plus ancienne (horloge 0) de P3 pour F2 : P1 doit ceder le jeton.
        protocol.receiveRequest(new TokenRequest("r-p3", "P3", 0, List.of(2), Instant.now(), 1));

        verify(peerClient, timeout(2000)).sendTransfer(
                eq("P3"), argThat(t -> t.forkId() == 2 && t.toId().equals("P3")));
        assertThat(protocol.hasToken(2)).isFalse();

        acquisition.cancel(true);
    }

    @Test
    @DisplayName("le philosophe conserve son jeton face a une demande moins prioritaire")
    void keepsTokenAgainstNewerRequest() throws Exception {
        when(peerClient.sendTransfer(anyString(), any())).thenReturn(true);
        TokenProtocol protocol = new TokenProtocol(
                properties("P1", List.of(1, 2, 3), 5000, 1), peerClient, publisher, new LamportClock());

        Future<Boolean> acquisition = pool.submit(() -> protocol.acquire(List.of(1, 2, 3)));
        com.ing2.dining.philosopher.support.Await.until(
                () -> protocol.view().activeRequestId() != null, 2000);

        protocol.receiveTransfer(new TokenTransfer("t-2", 2, "P2", "P1", 5, Instant.now()));

        protocol.receiveRequest(new TokenRequest("r-p3", "P3", Long.MAX_VALUE, List.of(2), Instant.now(), 1));

        // Attendre un peu : aucun transfert de F2 ne doit avoir lieu.
        Thread.sleep(200);
        verify(peerClient, never()).sendTransfer(eq("P3"), any());
        assertThat(protocol.hasToken(2)).isTrue();

        acquisition.cancel(true);
    }

    @Test
    @DisplayName("une demande non satisfaite echoue apres le nombre de tentatives configure")
    void failsAfterTimeout() {
        when(peerClient.sendTransfer(anyString(), any())).thenReturn(true);
        TokenProtocol protocol = new TokenProtocol(
                properties("P1", List.of(1, 2), 150, 1), peerClient, publisher, new LamportClock());

        boolean acquired = protocol.acquire(List.of(1, 2));

        assertThat(acquired).isFalse();
        assertThat(protocol.isEating()).isFalse();
        assertThat(events).anyMatch(e -> e.type() == EventType.REQUEST_SENT);
        assertThat(events).anyMatch(e -> e.type() == EventType.ERROR);
    }

    @Test
    @DisplayName("une demande retransmise n'est traitee qu'une fois (idempotence)")
    void deduplicatesRequests() {
        when(peerClient.sendTransfer(anyString(), any())).thenReturn(true);
        TokenProtocol protocol = new TokenProtocol(
                properties("P2", List.of(2, 3), 1000, 1), peerClient, publisher, new LamportClock());
        TokenRequest request = new TokenRequest("r-1", "P1", 3, List.of(2), Instant.now(), 1);

        assertThat(protocol.receiveRequest(request)).isTrue();
        assertThat(protocol.receiveRequest(request)).isFalse();

        // Le jeton de F2 a ete cede une seule fois.
        verify(peerClient).sendTransfer(eq("P1"), argThat(t -> t.forkId() == 2));
    }

    @Test
    @DisplayName("un transfert adresse a un autre philosophe est rejete")
    void rejectsTransferForAnotherPhilosopher() {
        TokenProtocol protocol = new TokenProtocol(
                properties("P1", List.of(1, 2), 1000, 1), peerClient, publisher, new LamportClock());

        assertThat(protocol.receiveTransfer(
                new TokenTransfer("t-x", 2, "P2", "P3", 1, Instant.now()))).isFalse();
        assertThat(protocol.hasToken(2)).isFalse();
    }
}
