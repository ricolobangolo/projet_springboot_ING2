package com.ing2.dining.coordination.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.ing2.dining.coordination.service.DistributedLockManager;

/**
 * Tests d'integration de l'API de coordination (backend local).
 */
@SpringBootTest
class LockControllerTest {

    private static final Pattern LEASE_ID = Pattern.compile("\"leaseId\":\"([^\"]+)\"");

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private DistributedLockManager lockManager;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        lockManager.reset();
    }

    private static String acquireBody(String owner, long timeoutMs) {
        return """
                {"ownerId":"%s","timeoutMs":%d,"leaseMs":30000}""".formatted(owner, timeoutMs);
    }

    @Test
    @DisplayName("acquisition puis liberation d'un verrou")
    void acquireAndRelease() throws Exception {
        MvcResult acquired = mockMvc.perform(post("/api/locks/fork-1/acquire")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acquireBody("P1", 1000)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted", is(true)))
                .andReturn();

        Matcher matcher = LEASE_ID.matcher(acquired.getResponse().getContentAsString());
        assertThat(matcher.find()).isTrue();
        String leaseId = matcher.group(1);

        mockMvc.perform(post("/api/locks/fork-1/renew")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"P1\",\"leaseId\":\"%s\",\"leaseMs\":30000}"
                                .formatted(leaseId)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/locks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(1)))
                .andExpect(jsonPath("$[0].ownerId", is("P1")));

        mockMvc.perform(post("/api/locks/fork-1/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"P1\",\"leaseId\":\"%s\"}".formatted(leaseId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.released", is(true)));

        mockMvc.perform(get("/api/locks")).andExpect(jsonPath("$.length()", is(0)));
    }

    @Test
    @DisplayName("une seconde acquisition concurrente est refusee")
    void secondAcquisitionDenied() throws Exception {
        mockMvc.perform(post("/api/locks/fork-1/acquire")
                .contentType(MediaType.APPLICATION_JSON)
                .content(acquireBody("P1", 1000)));

        mockMvc.perform(post("/api/locks/fork-1/acquire")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acquireBody("P2", 100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted", is(false)));
    }

    @Test
    @DisplayName("une liberation avec un mauvais bail est refusee (409)")
    void releaseWithWrongLeaseConflicts() throws Exception {
        mockMvc.perform(post("/api/locks/fork-1/acquire")
                .contentType(MediaType.APPLICATION_JSON)
                .content(acquireBody("P1", 1000)));

        mockMvc.perform(post("/api/locks/fork-1/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"P1\",\"leaseId\":\"inconnu\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.released", is(false)));
    }

    @Test
    @DisplayName("l'information de coordination expose le backend")
    void exposesInfo() throws Exception {
        mockMvc.perform(get("/api/coordination/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.backend", is("local")));
    }

    @Test
    @DisplayName("les acquisitions et liberations exigent des identifiants non blancs")
    void lockOwnerAndLeaseIdsAreRequired() throws Exception {
        mockMvc.perform(post("/api/locks/fork-1/acquire")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\" \",\"timeoutMs\":100,\"leaseMs\":1000}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/locks/fork-1/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"P1\",\"leaseId\":\" \"}"))
                .andExpect(status().isBadRequest());
    }
}
