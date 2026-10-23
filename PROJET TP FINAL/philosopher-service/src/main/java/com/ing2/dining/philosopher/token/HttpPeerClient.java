package com.ing2.dining.philosopher.token;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

import com.ing2.dining.common.protocol.TokenRequest;
import com.ing2.dining.common.protocol.TokenTransfer;
import com.ing2.dining.philosopher.config.PhilosopherProperties;

/**
 * Transport HTTP du protocole a jetons : chaque message est un POST JSON vers
 * {@code /api/token/request} ou {@code /api/token/transfer}.
 *
 * <p>Les envois sont retentes (deux tentatives) et les echecs sont journalises sans
 * interrompre le philosophe : le protocole s'appuie sur les timeouts et la
 * retransmission des demandes pour tolerer un pair momentanement indisponible.
 */
@Component
public class HttpPeerClient implements PeerClient {

    private static final Logger log = LoggerFactory.getLogger(HttpPeerClient.class);
    private static final int MAX_ATTEMPTS = 2;

    private final RestClient restClient;
    private final PhilosopherProperties properties;

    public HttpPeerClient(RestClient philosopherRestClient, PhilosopherProperties properties) {
        this.restClient = philosopherRestClient;
        this.properties = properties;
    }

    @Override
    public void broadcastRequest(Iterable<String> peerIds, TokenRequest request) {
        for (String peerId : peerIds) {
            if (peerId.equals(properties.id())) {
                continue;
            }
            String baseUrl = peerUrl(peerId);
            if (baseUrl == null) {
                log.warn("Aucune URL configuree pour le pair {}", peerId);
                continue;
            }
            boolean sent = false;
            for (int attempt = 1; attempt <= MAX_ATTEMPTS && !sent; attempt++) {
                try {
                    restClient.post()
                            .uri(baseUrl + "/api/token/request")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(request)
                            .retrieve()
                            .toBodilessEntity();
                    sent = true;
                } catch (RuntimeException e) {
                    if (attempt == MAX_ATTEMPTS) {
                        log.warn("Demande {} non delivree a {} : {}", request.requestId(), peerId, e.getMessage());
                    }
                }
            }
        }
    }

    @Override
    public boolean sendTransfer(String peerId, TokenTransfer transfer) {
        String baseUrl = peerUrl(peerId);
        if (baseUrl == null) {
            log.warn("Aucune URL configuree pour le pair {}, jeton {} non transmis", peerId, transfer.forkId());
            return false;
        }
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                restClient.post()
                        .uri(baseUrl + "/api/token/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(transfer)
                        .retrieve()
                        .toBodilessEntity();
                return true;
            } catch (RuntimeException e) {
                if (attempt == MAX_ATTEMPTS) {
                    log.warn("Jeton {} non transmis a {} : {}", transfer.forkId(), peerId, e.getMessage());
                }
            }
        }
        return false;
    }

    /**
     * Recherche l'URL d'un pair. La recherche est insensible a la casse afin de
     * tolerer les cles fournies par des variables d'environnement
     * ({@code APP_PHILOSOPHER_PEERS_P2}).
     */
    private String peerUrl(String peerId) {
        String url = properties.peers().get(peerId);
        if (url != null) {
            return url;
        }
        for (Map.Entry<String, String> entry : properties.peers().entrySet()) {
            if (entry.getKey().equalsIgnoreCase(peerId)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
