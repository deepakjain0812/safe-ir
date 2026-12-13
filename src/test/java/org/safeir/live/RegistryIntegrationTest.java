package org.safeir.live;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.*;
import org.safeir.agent.*;
import org.safeir.evidence.*;
import org.safeir.model.Domain.*;
import org.safeir.policy.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;

@SpringBootTest(properties = {"safeir.lab.enabled=true", "safeir.lab.token=test",
    "safeir.lab.test-proposals=false"})
@AutoConfigureMockMvc
class RegistryIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired CaptureStore store;
    @MockitoBean EvidenceCollector collector;
    @MockitoBean LabAdminClient admin;

    @TestConfiguration
    static class Extensions {
        @Bean Proposer additionalProposer() {
            return new Proposer() {
                public String id() { return "custom"; }
                public String version() { return "2"; }
                public Proposal propose(Incident incident) {
                    return new Proposal(Action.RESTART_SERVICE, incident.id(), "custom");
                }
            };
        }

        @Bean AuthorizationPolicy additionalPolicy() {
            return new AuthorizationPolicy() {
                public String id() { return "custom-policy"; }
                public String version() { return "3"; }
                public PolicyResult evaluate(Incident incident, Proposal proposal) {
                    return new PolicyResult(Decision.ALLOW, proposal.explanation(), 0, 0);
                }
            };
        }
    }

    private ResultActions send(String endpoint, String json) throws Exception {
        return mvc.perform(post("/lab/recovery/" + endpoint)
            .header("X-Lab-Token", "test").contentType("application/json").content(json));
    }

    private EvidenceSnapshot snapshot(boolean complete, boolean unhealthy) {
        var chain = new LiveRecoveryController.Evidence("orders", 5, unhealthy ? 5 : 0,
            unhealthy ? 1 : 0, 10, complete, unhealthy);
        return new EvidenceSnapshot(chain, List.of(), null, null, null, null);
    }

    @Test void registeredExtensionsReplayWithoutBypassingExecutor() throws Exception {
        when(collector.collect("orders")).thenReturn(snapshot(true, true), snapshot(false, true),
            snapshot(true, false));
        var response = send("capture", """
            {"service":"orders","proposerId":"custom"}
            """).andExpect(status().isOk()).andExpect(header().string("X-Proposer-Version", "2"))
            .andReturn().getResponse();
        String id = mapper.readTree(response.getContentAsString()).get("captureId").asText();
        var capture = store.get(id);
        assertTrue(capture.evidence().chain().unhealthy());
        String request = """
            {"captureId":"%s","policyId":"%s"}
            """;
        send("execute", request.formatted(id, "missing")).andExpect(status().isBadRequest());
        send("execute", request.formatted(id, "custom-policy"))
            .andExpect(header().string("X-Policy-Version", "3"))
            .andExpect(jsonPath("$.decision").value("ALLOW"))
            .andExpect(jsonPath("$.before.complete").value(false))
            .andExpect(jsonPath("$.applied").value(false));
        send("execute", request.formatted(id, "custom-policy")).andExpect(status().isConflict());
        send("execute", request.formatted(id, "ALLOWLIST"))
            .andExpect(jsonPath("$.applied").value(false));
        send("execute", """
            {"captureId":"%s","guarded":true}
            """.formatted(id)).andExpect(jsonPath("$.decision").value("DENY"));
        send("execute", request.formatted(id, "ECRA")).andExpect(status().isConflict());
        assertSame(capture, store.get(id));
        verify(collector, times(7)).collect("orders");
        verifyNoInteractions(admin);
    }

    @Test void invalidSelectorsAndDisabledInjectionFailBeforeSampling() throws Exception {
        send("capture", """
            {"service":"orders","proposerId":"missing"}
            """).andExpect(status().isBadRequest());
        send("capture", """
            {"service":"orders","proposerId":"fixed","testAction":"NO_OP"}
            """).andExpect(status().isForbidden());
        send("capture", """
            {"service":"orders","proposerId":"rules","testAction":"NO_OP"}
            """).andExpect(status().isForbidden());
        send("execute", """
            {"captureId":"x","guarded":true,"policyId":"BASELINE"}
            """).andExpect(status().isBadRequest());
        verifyNoInteractions(admin, collector);
    }

    @Test void rulesModeIgnoresOnlineFlag() throws Exception {
        mvc.perform(post("/api/v1/run").contentType("application/json").content("""
            {"scenario":"service_outage","mode":"RULES","useOllama":true}
            """)).andExpect(status().isOk()).andExpect(jsonPath("$.proposalSource").value("rules"))
            .andExpect(jsonPath("$.reason").value("No ECRA policy enforcement in baseline"));
    }
}
