package com.ing2.dining.common.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ForkRequestQueueTest {

    private static TokenRequest request(String id, long clock, String requester) {
        return new TokenRequest("req-" + id, requester, clock, List.of(1, 2), Instant.now(), 1);
    }

    @Test
    @DisplayName("les demandes sont servies dans l'ordre logique, pas dans l'ordre d'arrivee")
    void servesInLogicalOrder() {
        ForkRequestQueue queue = new ForkRequestQueue(1);

        queue.enqueue(request("b", 20L, "P2"));
        queue.enqueue(request("a", 10L, "P1"));
        queue.enqueue(request("c", 30L, "P3"));

        assertThat(queue.poll()).get().extracting(TokenRequest::requesterId).isEqualTo("P1");
        assertThat(queue.poll()).get().extracting(TokenRequest::requesterId).isEqualTo("P2");
        assertThat(queue.poll()).get().extracting(TokenRequest::requesterId).isEqualTo("P3");
        assertThat(queue.poll()).isEmpty();
    }

    @Test
    @DisplayName("a horodatage egal, l'ordre total departage par identifiant (equite)")
    void tiesBrokenByIdentifier() {
        ForkRequestQueue queue = new ForkRequestQueue(1);

        queue.enqueue(request("z", 5L, "P9"));
        queue.enqueue(request("y", 5L, "P3"));

        assertThat(queue.poll()).get().extracting(TokenRequest::requesterId).isEqualTo("P3");
        assertThat(queue.poll()).get().extracting(TokenRequest::requesterId).isEqualTo("P9");
    }

    @Test
    @DisplayName("une demande deja memorisee n'est pas dupliquee (idempotence des retransmissions)")
    void duplicateRequestIsIgnored() {
        ForkRequestQueue queue = new ForkRequestQueue(1);
        TokenRequest r = request("a", 10L, "P1");

        assertThat(queue.enqueue(r)).isTrue();
        assertThat(queue.enqueue(r)).isFalse();
        assertThat(queue.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("les demandes d'un philosophe servi peuvent etre retirees de la file")
    void removeRequesterClearsPending() {
        ForkRequestQueue queue = new ForkRequestQueue(1);
        queue.enqueue(request("a", 10L, "P1"));
        queue.enqueue(request("b", 11L, "P2"));

        assertThat(queue.removeRequester("P1")).isEqualTo(1);
        assertThat(queue.pending()).extracting(TokenRequest::requesterId).containsExactly("P2");
    }
}
