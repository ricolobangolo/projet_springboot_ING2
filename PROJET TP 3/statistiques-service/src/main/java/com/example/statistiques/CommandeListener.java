package com.example.statistiques;

import tools.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class CommandeListener {

    private final ObjectMapper objectMapper;
    private final StatistiquesService statistiques;

    public CommandeListener(ObjectMapper objectMapper, StatistiquesService statistiques) {
        this.objectMapper = objectMapper;
        this.statistiques = statistiques;
    }

    @KafkaListener(topics = "commandes-creees", groupId = "statistiques-group")
    public void consommer(String message) throws Exception {
        statistiques.enregistrer(objectMapper.readValue(message, CommandeEvent.class));
    }
}
