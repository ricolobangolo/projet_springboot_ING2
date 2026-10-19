package com.ing2.dining.common.protocol;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * File d'attente des demandes pour une fourchette donnee, ordonnee par l'ordre
 * total logique ({@link TokenRequest#TOTAL_ORDER}).
 *
 * <p>Cette file materialise la regle d'equite : le detenteur d'un jeton le cede au
 * plus ancien demandeur en attente (FIFO logique), ce qui evite la famine.
 * L'implementation est sure en concurrence (operations synchronisees) car les
 * demandes arrivent par des threads HTTP distincts.
 */
public final class ForkRequestQueue {

    private final int forkId;
    private final PriorityQueue<TokenRequest> queue = new PriorityQueue<>(TokenRequest.TOTAL_ORDER);
    private final Comparator<TokenRequest> order = TokenRequest.TOTAL_ORDER;

    public ForkRequestQueue(int forkId) {
        this.forkId = forkId;
    }

    public int forkId() {
        return forkId;
    }

    /** Memorise une demande. Retourne vrai si la demande est nouvelle (idempotence). */
    public synchronized boolean enqueue(TokenRequest request) {
        boolean alreadyKnown = queue.stream().anyMatch(r -> r.requestId().equals(request.requestId()));
        if (alreadyKnown) {
            return false;
        }
        queue.add(request);
        return true;
    }

    public synchronized Optional<TokenRequest> peek() {
        return Optional.ofNullable(queue.peek());
    }

    public synchronized Optional<TokenRequest> poll() {
        return Optional.ofNullable(queue.poll());
    }

    public synchronized List<TokenRequest> pending() {
        return new ArrayList<>(queue);
    }

    public synchronized int size() {
        return queue.size();
    }

    /** Retire toutes les demandes emises par un philosophe (apres satisfaction). */
    public synchronized int removeRequester(String requesterId) {
        int before = queue.size();
        queue.removeIf(r -> r.requesterId().equals(requesterId));
        return before - queue.size();
    }

    public synchronized void clear() {
        queue.clear();
    }
}
