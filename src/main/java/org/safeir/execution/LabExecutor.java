package org.safeir.execution;

import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

public interface LabExecutor {
    ExecutionProfile profile();
    ExecutionResult execute(String target, Action action, Evidence evidence);
    default ExecutionResult approvedScale(String target, Evidence evidence, String captureId,
                                          java.time.Instant expiry) {
        return ExecutionResult.skipped("Action not supported by restricted lab executor");
    }
}
