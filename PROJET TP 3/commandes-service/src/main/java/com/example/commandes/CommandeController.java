package com.example.commandes;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/commandes")
public class CommandeController {

    public static final String TOPIC = "commandes-creees";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final List<CommandeEvent> published = new CopyOnWriteArrayList<>();

    public CommandeController(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CommandeEvent creer(@RequestBody CommandeRequest request) throws JacksonException {
        CommandeEvent event = request.toEvent();
        String json = objectMapper.writeValueAsString(event);
        // La cle client_id garantit l'ordre des commandes d'un meme client.
        kafkaTemplate.send(TOPIC, String.valueOf(event.client_id()), json);
        published.add(event);
        return event;
    }

    @GetMapping
    public List<CommandeEvent> list() {
        return List.copyOf(published);
    }
}
