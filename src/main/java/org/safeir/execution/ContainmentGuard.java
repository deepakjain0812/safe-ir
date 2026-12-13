package org.safeir.execution;

import org.safeir.live.LabTargets;
import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

public final class ContainmentGuard {
    private ContainmentGuard() {}

    static String refusal(String target, Action action, Evidence evidence) {
        if (!LabTargets.known(target)) return "Unknown lab service";
        if (action != Action.RESTART_SERVICE) return "Action not supported by restricted lab executor";
        if (evidence == null || !target.equals(evidence.service())) return "Evidence target mismatch";
        return null;
    }
}
