package com.ing2.dining.supervisor.web;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.ing2.dining.supervisor.service.ForkRegistry;

/**
 * Tests d'integration de l'API du superviseur (charge le contexte Spring complet).
 */
@SpringBootTest
@TestPropertySource(properties = {
        "app.supervisor.unsafe-delay-micros=2000",
        "app.supervisor.fork-count=5",
        "app.supervisor.locked=true"
})
class SupervisorControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ForkRegistry registry;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        registry.reset();
        registry.setLocked(true);
    }

    @Test
    @DisplayName("POST /api/forks/acquire attribue une fourchette libre")
    void acquireFork() throws Exception {
        mockMvc.perform(post("/api/forks/acquire")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"philosopherId\":\"P1\",\"forkIds\":[1,2]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted", is(true)))
                .andExpect(jsonPath("$.forkIds[0]", is(1)));
    }

    @Test
    @DisplayName("une seconde demande concurrente est refusee en mode verrouille")
    void secondAcquisitionIsDenied() throws Exception {
        mockMvc.perform(post("/api/forks/acquire")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"philosopherId\":\"P1\",\"forkIds\":[1]}"));

        mockMvc.perform(post("/api/forks/acquire")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"philosopherId\":\"P2\",\"forkIds\":[1]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted", is(false)))
                .andExpect(jsonPath("$.deniedFork", is(1)));
    }

    @Test
    @DisplayName("GET /api/forks expose l'etat des fourchettes")
    void forksAreExposed() throws Exception {
        mockMvc.perform(post("/api/forks/acquire")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"philosopherId\":\"P1\",\"forkIds\":[1]}"));

        mockMvc.perform(get("/api/forks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(5)))
                .andExpect(jsonPath("$[0].holderId", is("P1")));
    }

    @Test
    @DisplayName("le scenario de concurrence confirme la faille de la version naive")
    void raceDemoShowsFlaw() throws Exception {
        mockMvc.perform(post("/api/supervisor/demo/race")
                        .param("philosophers", "16")
                        .param("rounds", "100")
                        .param("locked", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.violations", greaterThanOrEqualTo(1)));
    }

    @Test
    @DisplayName("le scenario de concurrence ne produit aucune violation en mode verrouille")
    void raceDemoLockedIsClean() throws Exception {
        mockMvc.perform(post("/api/supervisor/demo/race")
                        .param("philosophers", "16")
                        .param("rounds", "100")
                        .param("locked", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.violations", is(0)));
    }

    @Test
    @DisplayName("un identifiant de philosophe absent, nul ou blanc est rejete")
    void philosopherIdMustBePresentAndNonBlank() throws Exception {
        for (String body : new String[] {
                "{\"forkIds\":[1]}",
                "{\"philosopherId\":null,\"forkIds\":[1]}",
                "{\"philosopherId\":\"   \",\"forkIds\":[1]}"
        }) {
            mockMvc.perform(post("/api/forks/acquire")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("le scenario de course rejette les charges excessives")
    void raceDemoRejectsExcessiveWork() throws Exception {
        mockMvc.perform(post("/api/supervisor/demo/race")
                        .param("philosophers", "65")
                        .param("rounds", "1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/supervisor/demo/race")
                        .param("philosophers", "1")
                        .param("rounds", "1001"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/supervisor/demo/race")
                        .param("philosophers", "26")
                        .param("rounds", "1000"))
                .andExpect(status().isBadRequest());
    }
}
