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

    @Test void rejectsExternalTargetsBeforeProbing() {
        assertThrows(IllegalArgumentException.class,
            () -> new HttpEvidenceCollector().collect("https://example.org"));
    }
}
