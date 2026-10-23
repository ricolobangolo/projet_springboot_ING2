package com.example.clients;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatistiquesClientsTest {

    private final StatistiquesClients statistiques = new StatistiquesClients();

    @Test
    void compteLesCommandesParClient() {
        statistiques.enregistrer(new CommandeEvent(1L, 2L, "PC", new BigDecimal("1200"), LocalDate.now()));
        statistiques.enregistrer(new CommandeEvent(2L, 2L, "Souris", new BigDecimal("25"), LocalDate.now()));
        statistiques.enregistrer(new CommandeEvent(3L, 1L, "PC", new BigDecimal("1200"), LocalDate.now()));

        assertThat(statistiques.nombreCommandes(2L)).isEqualTo(2);
        assertThat(statistiques.nombreCommandes(1L)).isEqualTo(1);
        assertThat(statistiques.nom(2L)).isEqualTo("Bob");
        assertThat(statistiques.tousLesClients()).hasSize(2);
    }
}
