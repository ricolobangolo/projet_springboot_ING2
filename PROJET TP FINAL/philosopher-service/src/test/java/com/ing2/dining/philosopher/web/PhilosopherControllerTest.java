package com.ing2.dining.philosopher.web;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.ing2.dining.philosopher.runtime.PhilosopherAgent;
import com.ing2.dining.philosopher.support.Await;

/**
 * Tests d'integration de l'API de pilotage.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "app.philosopher.id=P1",
        "app.philosopher.mode=NAIVE",
        "app.philosopher.auto-start=false",
        "app.philosopher.think-min-ms=5",
        "app.philosopher.think-max-ms=10",
        "app.philosopher.eat-min-ms=5",
        "app.philosopher.eat-max-ms=10",
        "app.philosopher.loop-delay-ms=5"
})
class PhilosopherControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private PhilosopherAgent agent;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        agent.stop();
    }

    @AfterEach
    void tearDown() {
        agent.stop();
    }

    @Test
    @DisplayName("GET /api/philosopher expose l'etat initial")
    void exposesStatus() throws Exception {
        mockMvc.perform(get("/api/philosopher"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.philosopherId", is("P1")))
                .andExpect(jsonPath("$.running", is(false)))
                .andExpect(jsonPath("$.state", is("THINKING")));
    }

    @Test
    @DisplayName("POST /start lance la boucle et produit des repas")
    void startsAndStops() throws Exception {
        mockMvc.perform(post("/api/philosopher/start"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running", is(true)));

        Await.until(() -> agent.status().meals() >= 1, 5000);

        mockMvc.perform(post("/api/philosopher/stop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running", is(false)));
    }

    @Test
    @DisplayName("POST /mode change la strategie")
    void switchesMode() throws Exception {
        mockMvc.perform(post("/api/philosopher/mode").param("mode", "SUPERVISED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode", is("SUPERVISED")));

        mockMvc.perform(post("/api/philosopher/mode").param("mode", "SUPERVISED_NAIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode", is("SUPERVISED_NAIVE")));
    }

    @Test
    @DisplayName("un mode inconnu est refuse en 400")
    void rejectsUnknownMode() throws Exception {
        mockMvc.perform(post("/api/philosopher/mode").param("mode", "INCONNU"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /config expose les fourchettes souhaitees")
    void exposesConfiguration() throws Exception {
        mockMvc.perform(get("/api/philosopher/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wantedForks[0]", is(1)))
                .andExpect(jsonPath("$.wantedForks[1]", is(2)))
                .andExpect(jsonPath("$.ownedFork", is(1)));
    }
}
