package com.example.statistiques;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatistiquesServiceTest {

    private final StatistiquesService statistiques = new StatistiquesService();

    @Test
    void calculeLeNombreParProduitEtLeChiffreAffairesMensuel() {
        statistiques.enregistrer(new CommandeEvent(1L, 2L, "PC",
                new BigDecimal("1200"), LocalDate.of(2026, 10, 2)));
        statistiques.enregistrer(new CommandeEvent(2L, 1L, "PC",
                new BigDecimal("800"), LocalDate.of(2026, 10, 12)));
        statistiques.enregistrer(new CommandeEvent(3L, 2L, "Souris",
                new BigDecimal("25"), LocalDate.of(2026, 11, 3)));

        assertThat(statistiques.nombreCommandes("PC")).isEqualTo(2);
        assertThat(statistiques.chiffreAffaires(YearMonth.of(2026, 10)))
                .isEqualByComparingTo("2000");
        assertThat(statistiques.chiffreAffaires(YearMonth.of(2026, 11)))
                .isEqualByComparingTo("25");
    }
}
