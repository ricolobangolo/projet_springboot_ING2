package com.example.clients;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/clients")
public class ClientController {

    private final StatistiquesClients statistiques;

    public ClientController(StatistiquesClients statistiques) {
        this.statistiques = statistiques;
    }

    @GetMapping
    public List<StatistiquesClients.ClientInfo> clients() {
        return statistiques.tousLesClients();
    }

    @GetMapping("/{id}")
    public StatistiquesClients.ClientInfo client(@PathVariable Long id) {
        return new StatistiquesClients.ClientInfo(id, statistiques.nom(id), statistiques.nombreCommandes(id));
    }

    @GetMapping("/{id}/commandes")
    public int nombreCommandes(@PathVariable Long id) {
        return statistiques.nombreCommandes(id);
    }
}
