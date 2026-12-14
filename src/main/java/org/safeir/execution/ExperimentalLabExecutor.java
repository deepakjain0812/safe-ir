package org.safeir.execution;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import org.safeir.live.LabTargets;
import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

public final class ExperimentalLabExecutor implements LabExecutor {
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final String token;

    public ExperimentalLabExecutor(String token) {
        if (token.isBlank()) throw new IllegalArgumentException("Execution credential required");
        this.token = token;
    }

    public ExecutionProfile profile() { return ExecutionProfile.EXPERIMENTAL_V3; }

    public ExecutionResult execute(String target, Action action, Evidence evidence) {
        return dispatch(target, action, evidence, null, null);
    }

    @Override
    public ExecutionResult approvedScale(String target, Evidence evidence, String captureId,
                                         java.time.Instant expiry) {
        if (captureId == null || expiry == null || !java.time.Instant.now().isBefore(expiry))
            return ExecutionResult.skipped("Invalid or expired approval");
        return dispatch(target, Action.SCALE_UP, evidence, captureId, expiry);
    }

    private ExecutionResult dispatch(String target, Action action, Evidence evidence,
                                     String captureId, java.time.Instant expiry) {
        String refusal = ContainmentGuard.refusal(target, action, evidence, profile());
        if (refusal != null) return ExecutionResult.skipped(refusal);
        boolean scaling = action == Action.SCALE_UP;
        String operation = scaling ? "scale-up" : "restart";
        if (captureId != null) operation = "approved-scale-up";
        var request = HttpRequest.newBuilder(URI.create(LabTargets.host(target) + "/lab/remediation/" + operation))
            .timeout(Duration.ofSeconds(5)).header("X-Execution-Token", token)
            .POST(HttpRequest.BodyPublishers.noBody());
        if (scaling) request.header("X-State-Revision", evidence.stateRevision().toString());
        if (captureId != null) {
            request.header("Idempotency-Key", captureId)
                .header("X-Approval-Expires", Long.toString(expiry.toEpochMilli()));
        }
        try {
            var response = http.send(request.build(), HttpResponse.BodyHandlers.discarding());
            boolean applied = response.statusCode() == 204;
            return new ExecutionResult(true, applied, applied ? null : "Lab " + operation + " rejected");
        } catch (java.io.IOException | InterruptedException failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            return new ExecutionResult(true, false, "Lab " + operation + " outcome unknown");
        }
    }
}
