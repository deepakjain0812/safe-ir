package org.safeir.evidence;

import java.time.Instant;
import java.util.List;
import org.safeir.live.LiveRecoveryController.Evidence;

/** /api/work observes the chain. Unavailable local measurements remain null. */
public record EvidenceSnapshot(Evidence chain, List<Probe> probes, Boolean localHealthy,
                               Long stateRevision, Integer queueDepth, Integer capacity) {
    public record Probe(Instant started, long latencyMs, Integer status) {}

    public EvidenceSnapshot {
        probes = List.copyOf(probes);
    }
}
