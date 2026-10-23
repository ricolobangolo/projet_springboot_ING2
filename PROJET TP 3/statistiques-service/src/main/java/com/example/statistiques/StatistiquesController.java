package com.example.statistiques;

import java.math.BigDecimal;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/statistiques")
public class StatistiquesController {

    private final StatistiquesService statistiques;

    public StatistiquesController(StatistiquesService statistiques) {
        this.statistiques = statistiques;
    }

    @GetMapping
    public Map<String, Object> resume() {
        return Map.of(
                "commandesParProduit", statistiques.commandesParProduit(),
                "chiffreAffairesParMois", statistiques.chiffreAffairesParMois());
    }

    @GetMapping("/produits/{produit}")
    public Map<String, Object> parProduit(@PathVariable String produit) {
        return Map.of("produit", produit, "nombreCommandes", statistiques.nombreCommandes(produit));
    }

    @GetMapping("/chiffre-affaires")
    public Map<String, Object> chiffreAffaires(@RequestParam String mois) {
        BigDecimal montant = statistiques.chiffreAffaires(java.time.YearMonth.parse(mois));
        return Map.of("mois", mois, "chiffreAffaires", montant);
    }
}
