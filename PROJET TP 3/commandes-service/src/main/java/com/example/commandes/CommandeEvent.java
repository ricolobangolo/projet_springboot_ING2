package com.example.commandes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Evenement publie dans le topic Kafka commandes-creees. */
public record CommandeEvent(
        Long commande_id,
        Long client_id,
        String produit,
        BigDecimal montant,
        LocalDate date) {
}
