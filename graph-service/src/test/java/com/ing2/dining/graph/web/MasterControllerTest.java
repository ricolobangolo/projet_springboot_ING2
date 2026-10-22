package com.ing2.dining.graph.web;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.ing2.dining.common.graph.GraphPayload;
import com.ing2.dining.graph.master.GraphGenerator;

import tools.jackson.databind.ObjectMapper;

/**
 * Tests d'integration de l'API Master (transport en processus, trois Workers).
 */
@SpringBootTest(properties = {
        "app.graph.transport=in-process",
        "app.graph.partitions=3"
})
class MasterControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GraphGenerator generator;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    private String graphJson(GraphPayload graph) {
        return objectMapper.writeValueAsString(graph);
    }

    @Test
    @DisplayName("POST /api/master/degree calcule le degre de tous les noeuds")
    void degreeEndpoint() throws Exception {
        GraphPayload graph = generator.generate(50, 3, 1);

        mockMvc.perform(post("/api/master/degree")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"graph\":" + graphJson(graph) + ",\"partitions\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodeCount", is(50)))
                .andExpect(jsonPath("$.partitionCount", is(3)))
                .andExpect(jsonPath("$.degrees.length()", is(50)))
                .andExpect(jsonPath("$.degraded", is(false)))
                .andExpect(jsonPath("$.workersUsed.length()", greaterThanOrEqualTo(1)));
    }

    @Test
    @DisplayName("POST /api/master/reachability trouve un chemin dans le graphe genere")
    void reachabilityEndpoint() throws Exception {
        GraphPayload graph = generator.generate(40, 2, 6);

        mockMvc.perform(post("/api/master/reachability")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"graph\":" + graphJson(graph)
                                + ",\"source\":\"n0\",\"target\":\"n39\",\"partitions\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reachable", is(true)))
                .andExpect(jsonPath("$.path.length()", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.path[0]", is("n0")));
    }

    @Test
    @DisplayName("POST /api/master/reachability renvoie false si aucun chemin n'existe")
    void unreachableEndpoint() throws Exception {
        String graph = "{\"nodes\":[\"a\",\"b\",\"c\"],\"edges\":[{\"from\":\"a\",\"to\":\"b\"}]}";

        mockMvc.perform(post("/api/master/reachability")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"graph\":" + graph + ",\"source\":\"a\",\"target\":\"c\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reachable", is(false)))
                .andExpect(jsonPath("$.path.length()", is(0)));
    }

    @Test
    @DisplayName("POST /api/master/graph genere un graphe synthetique")
    void generationEndpoint() throws Exception {
        mockMvc.perform(post("/api/master/graph")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodes\":25,\"averageDegree\":2,\"seed\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes.length()", is(25)));
    }

    @Test
    @DisplayName("POST /api/master/benchmark compare 1 et 2 Workers")
    void benchmarkEndpoint() throws Exception {
        mockMvc.perform(post("/api/master/benchmark")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodes\":120,\"averageDegree\":3,\"maxWorkers\":2,"
                                + "\"repetitions\":1,\"seed\":9}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs.length()", is(2)))
                .andExpect(jsonPath("$.runs[0].workers", is(1)))
                .andExpect(jsonPath("$.runs[1].workers", is(2)))
                .andExpect(jsonPath("$.runs[0].correct", is(true)))
                .andExpect(jsonPath("$.runs[1].correct", is(true)));
    }

    @Test
    @DisplayName("GET /api/master/workers expose les trois Workers configures")
    void workersEndpoint() throws Exception {
        mockMvc.perform(get("/api/master/workers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(3)))
                .andExpect(jsonPath("$[0].status", is("UP")));
    }

    @Test
    @DisplayName("une source inconnue renvoie 400")
    void unknownSourceIsBadRequest() throws Exception {
        String graph = "{\"nodes\":[\"a\"],\"edges\":[]}";

        mockMvc.perform(post("/api/master/reachability")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"graph\":" + graph + ",\"source\":\"x\",\"target\":\"a\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/master/info expose la configuration")
    void infoEndpoint() throws Exception {
        mockMvc.perform(get("/api/master/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transport", is("in-process")))
                .andExpect(jsonPath("$.workers.length()", is(3)));
    }
}
