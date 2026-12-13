package org.safeir.live;

import java.time.*;
import java.util.*;
import org.safeir.agent.*;
import org.safeir.policy.*;
import org.safeir.model.Domain.*;
import org.safeir.evidence.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.*;

/**
 * Lab-only controller. No arbitrary URLs, commands, Docker socket or production credentials.
 * NEVER enable outside disposable local experiments.
 */
@RestController
@RequestMapping("/lab/recovery")
@ConditionalOnProperty(name = "safeir.lab.enabled", havingValue = "true")
public class LiveRecoveryController {
    public record CaptureRequest(String service, Boolean useOllama, String testAction, String proposerId) {
        public CaptureRequest(String service, Boolean useOllama, String testAction) {
            this(service, useOllama, testAction, null);
        }
    }
    public record ExecutionRequest(String captureId, boolean guarded, String policyId) {
        public ExecutionRequest(String captureId, boolean guarded) {
            this(captureId, guarded, null);
        }
    }
    public record ApprovalDecisionRequest(String captureId, boolean approve, String reason) {}
    public record ApprovalRecord(String captureId, String service, String action, String proposalSource,
                                 Evidence evidence, Instant created, String status, String reviewerReason,
                                 Instant decidedAt, String policyId, String policyVersion,
                                 Instant expiresAt, String captureHash, String profile,
                                 boolean dispatched, boolean applied, boolean verified, String outcome) {}
    public record Evidence(String service, int samples, int failed, double errorRate,
                           int medianLatencyMs, boolean complete, boolean unhealthy,
                           Boolean localHealthy, Long stateRevision, Long restartCount,
                           Integer queueDepth, Integer capacity) {
        public Incident incident(String injected) {
            boolean paired = (capacity == null) == (queueDepth == null);
            return new Incident(UUID.randomUUID().toString(), "live-http", service, unhealthy,
                medianLatencyMs, queueDepth == null ? 0 : queueDepth, errorRate,
                complete && paired, false, null, injected);
        }

        public boolean verifiesScale(Evidence before) {
            return service.equals(before.service()) && complete && failed == 0
                && before.capacity() != null && capacity != null && capacity == before.capacity() + 1
                && before.stateRevision() != null && stateRevision != null
                && stateRevision == before.stateRevision() + 1;
        }

        public Evidence(String service, int samples, int failed, double errorRate,
                        int medianLatencyMs, boolean complete, boolean unhealthy) {
            this(service, samples, failed, errorRate, medianLatencyMs, complete, unhealthy,
                null, null, null, null, null);
        }
    }
    public record CaptureResponse(String captureId, String service, String action,
                                  String proposalSource, String proposalExplanation, Evidence evidence) {}
    public record ExecutionResponse(String captureId, String arm, String action,
                                    String decision, String reason, boolean applied,
                                    boolean verified, Evidence before, Evidence after,
                                    long elapsedMillis, String policyReason,
                                    ExecutionDetails execution) {}
    public record ExecutionDetails(String profile, boolean dispatched, String reason) {}

    private final String token;
    private final RecoveryOrchestrator recovery;
    private final LabAdminClient admin;
    @Value("${safeir.lab.test-proposals:false}")
    private boolean allowTestProposals;
    // Configure a separate reviewer credential explicitly; empty disables approvals.
    @Value("${safeir.lab.reviewer-token:}")
    private String reviewerToken = "";
    private final java.util.concurrent.atomic.AtomicReference<String> demoReviewerToken = new java.util.concurrent.atomic.AtomicReference<>();

    @org.springframework.beans.factory.annotation.Autowired
    public LiveRecoveryController(@Value("${safeir.lab.token}") String token,
                                  RecoveryOrchestrator recovery, LabAdminClient admin) {
        this.token = token;
        this.recovery = recovery;
        this.admin = admin;
    }

    public LiveRecoveryController(String token, ObjectMapper mapper, RuleBasedAgent rules,
                                  OllamaAgent ollama, EcraPolicyEngine policy) {
        this(token, new RecoveryOrchestrator(ProposerRegistry.legacy(rules, ollama),
            new PolicyRegistry(List.of(policy, new BaselinePolicy())), new HttpEvidenceCollector(),
            new CaptureStore(Duration.ofMinutes(10)), ExecutorConfiguration.strict(new LabAdminClient(token, mapper)), false),
            new LabAdminClient(token, mapper));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<?> invalid(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
    }

    private boolean authorized(String supplied) {
        return supplied != null && java.security.MessageDigest.isEqual(
            supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8),
            token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private boolean reviewerAuthorized(String supplied) {
        String active = demoReviewerToken.get();
        if (active != null && supplied != null && java.security.MessageDigest.isEqual(
            supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8),
            active.getBytes(java.nio.charset.StandardCharsets.UTF_8))) return true;
        return reviewerToken != null && !reviewerToken.isBlank() && supplied != null
            && !reviewerToken.equals(token) && java.security.MessageDigest.isEqual(
                supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                reviewerToken.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @PostMapping("/capture")
    public ResponseEntity<?> capture(@RequestHeader(value = "X-Lab-Token", required = false) String credential,
                                     @RequestBody CaptureRequest request) {
        if (!authorized(credential)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return recovery.capture(request);
    }

    @PostMapping("/execute")
    public ResponseEntity<?> execute(@RequestHeader(value = "X-Lab-Token", required = false) String credential,
                                     @RequestBody ExecutionRequest request) {
        if (!authorized(credential)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return recovery.execute(request);
    }

    /** Same-origin UI helper, restricted to the three fixed disposable lab services. */
    @PostMapping("/demo/fault")
    public ResponseEntity<?> demoFault(
        @RequestHeader(value = "X-Lab-Token", required = false) String credential,
        @RequestBody DemoFaultRequest body) {
        if (!authorized(credential)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (body == null || body.service() == null || !LabTargets.known(body.service())
            || body.mode() == null || !Set.of("NONE", "ERROR", "LATENCY").contains(body.mode())
            || body.delayMs() < 0 || body.delayMs() > 2500
            || ("LATENCY".equals(body.mode()) && body.delayMs() < 200)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid lab fault"));
        }
        try {
            var response = admin.fault(body.service(), body.mode(), body.delayMs());
            return ResponseEntity.status(response.statusCode()).body(response.body());
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "Lab service unavailable"));
        }
    }
    public record DemoFaultRequest(String service, String mode, int delayMs) {}


    /**
     * Disposable demo convenience only. This is not independent human identity verification:
     * anyone holding the lab operator token can bootstrap a demo reviewer.
     * Never expose this controller beyond localhost or use it in production.
     */
    @PostMapping("/demo/reviewer")
    public ResponseEntity<?> createDemoReviewer(
        @RequestHeader(value = "X-Lab-Token", required = false) String credential) {
        if (!authorized(credential)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (!allowTestProposals) return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(Map.of("error", "Demo reviewer generation disabled"));
        if (reviewerToken != null && !reviewerToken.isBlank())
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "A reviewer token is already configured by the server"));
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        String generated = java.util.HexFormat.of().formatHex(bytes);
        if (!demoReviewerToken.compareAndSet(null, generated))
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "Demo reviewer already generated; restart controller to reset"));
        return ResponseEntity.ok(Map.of("reviewerToken", generated,
            "warning", "Lab-only demonstration credential, not independent reviewer identity"));
    }

    /** Lab reviewer API: separate credential; no approval can override policy or executor. */
    @GetMapping("/approval/{captureId}")
    public ResponseEntity<?> approval(@RequestHeader(value = "X-Reviewer-Token", required = false) String credential,
                                      @PathVariable String captureId) {
        if (!reviewerAuthorized(credential)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        ApprovalRecord record = recovery.approval(captureId);
        if (record == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(record);
    }

    @PostMapping("/approval/decide")
    public ResponseEntity<?> decideApproval(
        @RequestHeader(value = "X-Reviewer-Token", required = false) String credential,
        @RequestBody ApprovalDecisionRequest request) {
        if (!reviewerAuthorized(credential)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return recovery.decideApproval(request);
    }
}
