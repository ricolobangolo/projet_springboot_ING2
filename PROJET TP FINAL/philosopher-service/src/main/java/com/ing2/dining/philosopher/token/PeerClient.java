package com.ing2.dining.philosopher.token;

import com.ing2.dining.common.protocol.TokenRequest;
import com.ing2.dining.common.protocol.TokenTransfer;

/**
 * Transport des messages du protocole a jetons.
 *
 * <p>L'implementation HTTP adresse les pairs par leur URL ; une implementation en
 * memoire est utilisee par les tests de concurrence pour executer plusieurs
 * philosophes dans la meme JVM et verifier les invariants du protocole.
 */
public interface PeerClient {

    /**
     * Diffuse une demande a tous les pairs indiques.
     *
     * @param peerIds identifiants des destinataires
     * @param request demande a transmettre
     */
    void broadcastRequest(Iterable<String> peerIds, TokenRequest request);

    /**
     * Transmet un jeton a un pair.
     *
     * @return vrai si le destinataire a accuse reception
     */
    boolean sendTransfer(String peerId, TokenTransfer transfer);
}
