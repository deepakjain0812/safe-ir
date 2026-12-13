package org.safeir.execution;

import org.safeir.live.LabTargets;
import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

public final class ContainmentGuard {
    private ContainmentGuard() {}

    static String refusal(String target, Action action, Evidence evidence) {
        return refusal(target, action, evidence, ExecutionProfile.STRICT_V2);
    }

    static String refusal(String target, Action action, Evidence evidence, ExecutionProfile profile) {
        if (!LabTargets.known(target)) return "Unknown lab service";
        if (evidence == null || !target.equals(evidence.service())) return "Evidence target mismatch";
        if (action == Action.RESTART_SERVICE) return null;
        if (action != Action.SCALE_UP || profile != ExecutionProfile.EXPERIMENTAL_V3)
            return "Action not supported by restricted lab executor";
        if (evidence.stateRevision() == null || evidence.stateRevision() < 0
                || evidence.capacity() == null || evidence.capacity() < 1
                || evidence.queueDepth() == null || evidence.queueDepth() < 0 || evidence.queueDepth() > 10_000)
            return "Missing or invalid capacity telemetry";
        return evidence.capacity() >= 4 ? "Capacity limit reached" : null;
    }
}
