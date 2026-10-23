package com.example.clients;

import tools.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class CommandeListener {

    private final ObjectMapper objectMapper;
    private final StatistiquesClients statistiques;

    public CommandeListener(ObjectMapper objectMapper, StatistiquesClients statistiques) {
        this.objectMapper = objectMapper;
        this.statistiques = statistiques;
    }

    @KafkaListener(topics = "commandes-creees", groupId = "clients-group")
    public void consommer(String message) throws Exception {
        CommandeEvent commande = objectMapper.readValue(message, CommandeEvent.class);
        statistiques.enregistrer(commande);
    }
}
