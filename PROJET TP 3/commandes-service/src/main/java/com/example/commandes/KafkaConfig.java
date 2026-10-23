package com.example.commandes;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaConfig {

    /** Trois partitions : utile pour observer la distribution des messages entre consommateurs. */
    @Bean
    public NewTopic commandesCreees() {
        return TopicBuilder.name(CommandeController.TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
