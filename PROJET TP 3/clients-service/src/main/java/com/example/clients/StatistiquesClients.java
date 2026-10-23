package com.example.clients;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class StatistiquesClients {

    private static final Logger log = LoggerFactory.getLogger(StatistiquesClients.class);

    private static final Map<Long, String> NOMS = Map.of(
            1L, "Alice",
            2L, "Bob",
            3L, "Carla");

    private final Map<Long, AtomicInteger> commandesParClient = new ConcurrentHashMap<>();

    public void enregistrer(CommandeEvent commande) {
        int total = commandesParClient
                .computeIfAbsent(commande.client_id(), id -> new AtomicInteger())
                .incrementAndGet();
        log.info("Commande {} : client {} ({}), produit {}, montant {} -> total {} commande(s)",
                commande.commande_id(), nom(commande.client_id()), commande.client_id(),
                commande.produit(), commande.montant(), total);
    }

    public String nom(Long clientId) {
        return NOMS.getOrDefault(clientId, "Client " + clientId);
    }

    public int nombreCommandes(Long clientId) {
        AtomicInteger compteur = commandesParClient.get(clientId);
        return compteur == null ? 0 : compteur.get();
    }

    public List<ClientInfo> tousLesClients() {
        return commandesParClient.entrySet().stream()
                .map(e -> new ClientInfo(e.getKey(), nom(e.getKey()), e.getValue().get()))
                .sorted((a, b) -> Long.compare(a.id(), b.id()))
                .toList();
    }

    public record ClientInfo(Long id, String nom, int nombreCommandes) {
    }
}
