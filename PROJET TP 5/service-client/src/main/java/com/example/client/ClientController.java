package com.example.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/clients")
public class ClientController {

    /** Delai simule (section 8 du TP) : 0 par defaut, 10000 pour un service lent. */
    private final long slowDelayMs;

    public ClientController(@Value("${client.slow-delay-ms:0}") long slowDelayMs) {
        this.slowDelayMs = slowDelayMs;
    }

    @GetMapping("/{id}")
    public Client getClient(@PathVariable Long id) throws InterruptedException {
        if (slowDelayMs > 0) {
            Thread.sleep(slowDelayMs);
        }
        return new Client(id, "Alice");
    }
}
