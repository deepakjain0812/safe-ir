package org.safeir.execution;

public record ExecutionResult(boolean dispatched, boolean applied, String reason) {
    public static ExecutionResult skipped(String reason) {
        return new ExecutionResult(false, false, reason);
    }
}
