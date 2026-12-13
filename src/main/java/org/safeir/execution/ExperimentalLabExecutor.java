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
        String refusal = ContainmentGuard.refusal(target, action, evidence);
        if (refusal != null) return ExecutionResult.skipped(refusal);
        var request = HttpRequest.newBuilder(URI.create(LabTargets.host(target) + "/lab/remediation/restart"))
            .timeout(Duration.ofSeconds(5)).header("X-Execution-Token", token)
            .POST(HttpRequest.BodyPublishers.noBody()).build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.discarding());
            boolean applied = response.statusCode() == 204;
            return new ExecutionResult(true, applied, applied ? null : "Lab restart rejected");
        } catch (java.io.IOException | InterruptedException failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            return new ExecutionResult(true, false, "Restart outcome unknown");
        }
    }
}
