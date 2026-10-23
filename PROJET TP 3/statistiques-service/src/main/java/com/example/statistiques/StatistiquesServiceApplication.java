package com.example.statistiques;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.kafka.annotation.EnableKafka;

@SpringBootApplication
@EnableKafka
public class StatistiquesServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(StatistiquesServiceApplication.class, args);
    }
}
