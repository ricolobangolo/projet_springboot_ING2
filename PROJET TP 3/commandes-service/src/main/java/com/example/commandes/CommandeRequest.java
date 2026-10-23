package com.example.commandes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Corps de la requete POST /commandes. */
public record CommandeRequest(
        Long commande_id,
        Long client_id,
        String produit,
        BigDecimal montant,
        LocalDate date) {

    public CommandeEvent toEvent() {
        return new CommandeEvent(commande_id, client_id, produit, montant,
                date == null ? LocalDate.now() : date);
    }
}
