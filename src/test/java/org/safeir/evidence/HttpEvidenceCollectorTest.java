package org.safeir.evidence;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.safeir.evidence.EvidenceSnapshot.Probe;

class HttpEvidenceCollectorTest {
    @Test void keepsOrderedSamplesAndDistinguishesErrorsFromMissingResponses() {
        var samples = new ArrayList<Probe>();
        for (int ms : new int[]{5, 1, 4, 3, 2})
            samples.add(new Probe(Instant.EPOCH, ms, ms == 1 ? 503 : 200));
        var first = HttpEvidenceCollector.summarize("orders", samples);
        assertTrue(first.chain().complete());
        assertFalse(first.chain().unhealthy());
        assertEquals(0.2, first.chain().errorRate());
        assertEquals(3, first.chain().medianLatencyMs());
        assertNull(first.queueDepth());
        assertNull(first.localHealthy());
        assertNull(first.capacity());
        assertNull(first.stateRevision());
        samples.set(0, new Probe(Instant.EPOCH, 5000, null));
        assertEquals(5, first.probes().get(0).latencyMs());
        assertThrows(UnsupportedOperationException.class, () -> first.probes().clear());
        var second = HttpEvidenceCollector.summarize("orders", samples);
        assertFalse(second.chain().complete());
        assertTrue(second.chain().unhealthy());
        assertEquals(2, second.chain().failed());
    }

    @Test void metricsAreTargetBoundAndNeverCoercedToZero() throws Exception {
        var raw = HttpEvidenceCollector.summarize("orders", List.of(new Probe(Instant.EPOCH, 1, 200)));
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var node = mapper.readTree("""
            {"service":"orders","capacity":1,"queueDepth":0,"faultRevision":0,
             "restartCount":2,"localHealthy":true}
            """);
        var snapshot = HttpEvidenceCollector.enrich(raw, node);
        assertEquals(0, snapshot.queueDepth());
        assertEquals(1, snapshot.capacity());
        assertEquals(0L, snapshot.stateRevision());
        assertEquals(2L, snapshot.chain().restartCount());
        assertTrue(snapshot.localHealthy());
        assertSame(raw, HttpEvidenceCollector.enrich(raw, mapper.readTree("""
            {"service":"inventory","capacity":2}
            """)));
        for (String value : List.of("null", "-1", "10001", "0.1", "false", "\"0\"")) {
            var invalid = mapper.readTree("{\"service\":\"orders\",\"queueDepth\":" + value + "}");
            assertNull(HttpEvidenceCollector.enrich(raw, invalid).queueDepth());
        }
    }

    @Test void incompleteSignalPreservesObservedFailure() throws Exception {
        var raw = HttpEvidenceCollector.summarize("orders", List.of(new Probe(Instant.EPOCH, 1, 503)));
        var metrics = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
            {"service":"orders","faultMode":"INCOMPLETE"}
            """);
        var result = HttpEvidenceCollector.enrich(raw, metrics);
        assertFalse(result.chain().complete());
        assertEquals(1, result.chain().failed());
        assertEquals(raw.probes(), result.probes());
    }

    @Test void rejectsExternalTargetsBeforeProbing() {
        assertThrows(IllegalArgumentException.class,
            () -> new HttpEvidenceCollector().collect("https://example.org"));
    }
}
