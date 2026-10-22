package com.ing2.dining.monitor.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.ing2.dining.monitor.service.EventStore;

/**
 * Tests d'integration de l'API du moniteur.
 */
@SpringBootTest
class MonitorControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private EventStore store;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        store.clear();
    }

    private static String hungry(String eventId, String philosopherId, long clock) {
        return """
                {"eventId":"%s","philosopherId":"%s","type":"HUNGRY","lamportClock":%d,
                 "wallClock":"2026-01-01T10:00:00Z","forks":[],"details":""}"""
                .formatted(eventId, philosopherId, clock);
    }

    @Test
    @DisplayName("un evenement est accepte puis visible dans l'instantane")
    void ingestsEvent() throws Exception {
        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hungry("e1", "P1", 1)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted", is(true)));

        mockMvc.perform(get("/api/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.philosopherCount", is(1)))
                .andExpect(jsonPath("$.philosophers[0].state", is("HUNGRY")));
    }

    @Test
    @DisplayName("un evenement retransmis n'est pas compte deux fois")
    void deduplicatesRetransmissions() throws Exception {
        String payload = hungry("e1", "P1", 1);
        mockMvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isAccepted());
        mockMvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.duplicate", is(true)));

        mockMvc.perform(get("/api/events").param("philosopherId", "P1"))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    @DisplayName("le lot d'evenements est accepte")
    void ingestsBatch() throws Exception {
        String batch = "[" + hungry("e1", "P1", 1) + "," + hungry("e2", "P2", 1) + "]";

        mockMvc.perform(post("/api/events/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.recorded", is(2)));

        mockMvc.perform(get("/api/philosophers"))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    @DisplayName("le tableau de bord statique est servi")
    void servesDashboardPage() throws Exception {
        // La racine est servie par la page d'accueil, qui redirige vers index.html.
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Moniteur")))
                .andExpect(content().string(containsString("/app.js")));
    }

    @Test
    @DisplayName("la remise a zero vide le magasin")
    void resetsStore() throws Exception {
        mockMvc.perform(post("/api/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(hungry("e1", "P1", 1)));

        mockMvc.perform(post("/api/monitor/reset"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stored", is(0)));

        mockMvc.perform(get("/api/philosophers")).andExpect(jsonPath("$", hasSize(0)));
    }
}
