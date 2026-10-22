package com.ing2.dining.common.protocol;

import java.util.Objects;

/**
 * Etat local d'une fourchette detenue par un philosophe (protocole a jetons).
 *
 * <p>Invariant : une fourchette est soit detenue localement (jeton present), soit
 * confiee a un autre philosophe (jeton envoye). Il n'y a donc jamais duplication
 * du droit d'acces.
 */
public final class ForkToken {

    private final int forkId;
    private volatile String tokenHolderId;
    private volatile boolean tokenPresent;
    private volatile String pendingReceiverId;
    private volatile TokenRequest lastRequest;

    public ForkToken(int forkId, String ownerId) {
        this.forkId = forkId;
        this.tokenHolderId = Objects.requireNonNull(ownerId, "ownerId");
        this.tokenPresent = true;
    }

    public int forkId() {
        return forkId;
    }

    public String tokenHolderId() {
        return tokenHolderId;
    }

    public boolean isTokenPresent() {
        return tokenPresent;
    }

    public String pendingReceiverId() {
        return pendingReceiverId;
    }

    public TokenRequest lastRequest() {
        return lastRequest;
    }

    public void remember(TokenRequest request) {
        if (lastRequest == null || TokenRequest.TOTAL_ORDER.compare(request, lastRequest) < 0) {
            this.lastRequest = request;
        }
    }

    public void clearRequest() {
        this.lastRequest = null;
    }

    /** Marque le jeton comme envoye vers un destinataire (le droit quitte ce philosophe). */
    public void send(String receiverId) {
        this.tokenHolderId = receiverId;
        this.tokenPresent = false;
        this.pendingReceiverId = receiverId;
    }

    /** Reception du jeton (ce philosophe devient detenteur du droit). */
    public void receive(String fromId) {
        this.tokenHolderId = fromId;
        this.tokenPresent = true;
        this.pendingReceiverId = null;
    }
}
