package com.example.statistiques;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class StatistiquesService {

    private static final Logger log = LoggerFactory.getLogger(StatistiquesService.class);

    private final Map<String, AtomicLong> commandesParProduit = new ConcurrentHashMap<>();
    private final Map<YearMonth, BigDecimal> chiffreAffairesParMois = new ConcurrentHashMap<>();

    public synchronized void enregistrer(CommandeEvent commande) {
        commandesParProduit
                .computeIfAbsent(commande.produit(), p -> new AtomicLong())
                .incrementAndGet();
        if (commande.date() != null && commande.montant() != null) {
            YearMonth mois = YearMonth.from(commande.date());
            chiffreAffairesParMois.merge(mois, commande.montant(), BigDecimal::add);
        }
        log.info("Statistiques mises a jour : produit={} total={} mois={} CA={}",
                commande.produit(), nombreCommandes(commande.produit()),
                commande.date(), chiffreAffaires(commande.date()));
    }

    public long nombreCommandes(String produit) {
        AtomicLong compteur = commandesParProduit.get(produit);
        return compteur == null ? 0 : compteur.get();
    }

    public BigDecimal chiffreAffaires(YearMonth mois) {
        return chiffreAffairesParMois.getOrDefault(mois, BigDecimal.ZERO);
    }

    public BigDecimal chiffreAffaires(java.time.LocalDate date) {
        return date == null ? BigDecimal.ZERO : chiffreAffaires(YearMonth.from(date));
    }

    public Map<String, Long> commandesParProduit() {
        Map<String, Long> resultat = new TreeMap<>();
        commandesParProduit.forEach((produit, compteur) -> resultat.put(produit, compteur.get()));
        return resultat;
    }

    public Map<String, BigDecimal> chiffreAffairesParMois() {
        Map<String, BigDecimal> resultat = new LinkedHashMap<>();
        new TreeMap<>(chiffreAffairesParMois)
                .forEach((mois, montant) -> resultat.put(mois.toString(), montant));
        return resultat;
    }
}
