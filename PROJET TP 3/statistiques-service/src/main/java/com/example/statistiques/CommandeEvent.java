package com.example.statistiques;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CommandeEvent(
        Long commande_id,
        Long client_id,
        String produit,
        BigDecimal montant,
        LocalDate date) {
}
