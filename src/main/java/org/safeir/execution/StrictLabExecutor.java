package org.safeir.execution;

import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

public final class StrictLabExecutor implements LabExecutor {
    @FunctionalInterface
    public interface Reset {
        boolean apply(String target) throws Exception;
    }

    private final Reset reset;

    public StrictLabExecutor(Reset reset) { this.reset = reset; }

    public ExecutionProfile profile() { return ExecutionProfile.STRICT_V2; }

    public ExecutionResult execute(String target, Action action, Evidence evidence) {
        String refusal = ContainmentGuard.refusal(target, action, evidence);
        if (refusal != null) return ExecutionResult.skipped(refusal);
        if (!evidence.complete() || !evidence.unhealthy())
            return ExecutionResult.skipped("Executor requires complete evidence of active HTTP failure");
        try {
            boolean applied = reset.apply(target);
            return new ExecutionResult(true, applied, applied ? null : "Lab reset rejected");
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            return new ExecutionResult(true, false, "Lab reset failed");
        }
    }
}
