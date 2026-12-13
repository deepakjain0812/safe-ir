package org.safeir.execution;

import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

public interface LabExecutor {
    ExecutionProfile profile();
    ExecutionResult execute(String target, Action action, Evidence evidence);
}
