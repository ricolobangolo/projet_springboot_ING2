package com.ing2.dining.philosopher.token;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.ing2.dining.common.protocol.TokenRequest;
import com.ing2.dining.common.protocol.TokenTransfer;

/**
 * Reseau en memoire utilise par les tests de concurrence.
 *
 * <p>Il route les demandes et les transferts directement vers l'instance
 * {@link TokenProtocol} du destinataire, sans passer par HTTP ni par Spring. Cela
 * permet d'executer N philosophes dans la meme JVM et de verifier les invariants du
 * protocole (exclusion mutuelle, progression, equite) de maniere deterministe et
 * rapide.
 */
public class InMemoryNetwork implements PeerClient {

    private final Map<String, TokenProtocol> nodes = new ConcurrentHashMap<>();

    public void register(String philosopherId, TokenProtocol protocol) {
        nodes.put(philosopherId, protocol);
    }

    @Override
    public void broadcastRequest(Iterable<String> peerIds, TokenRequest request) {
        for (String peerId : peerIds) {
            TokenProtocol target = nodes.get(peerId);
            if (target != null) {
                target.receiveRequest(request);
            }
        }
    }

    @Override
    public boolean sendTransfer(String peerId, TokenTransfer transfer) {
        TokenProtocol target = nodes.get(peerId);
        return target != null && target.receiveTransfer(transfer);
    }
}
