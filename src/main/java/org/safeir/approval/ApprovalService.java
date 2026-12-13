package org.safeir.approval;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.safeir.evidence.EvidenceCollector;
import org.safeir.execution.*;
import org.safeir.live.CaptureStore;
import org.safeir.live.CaptureStore.Captured;
import org.safeir.live.LiveRecoveryController.*;
import org.safeir.model.Domain.*;
import org.safeir.policy.*;
import org.springframework.http.ResponseEntity;

/** One immutable ECRA approval per capture. A failed or uncertain attempt is never retried. */
public final class ApprovalService {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private final ConcurrentHashMap<String, ApprovalRecord> records = new ConcurrentHashMap<>();
    private final CaptureStore captures;
    private final PolicyRegistry policies;
    private final EvidenceCollector collector;
    private final LabExecutor executor;
    private final Clock clock;

    public ApprovalService(CaptureStore captures, PolicyRegistry policies, EvidenceCollector collector,
                           LabExecutor executor, Clock clock) {
        this.captures = captures;
        this.policies = policies;
        this.collector = collector;
        this.executor = executor;
        this.clock = clock;
    }

    private static String hash(Captured capture) {
        try {
            byte[] bytes = JSON.writeValueAsBytes(capture);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException | JsonProcessingException error) {
            throw new IllegalStateException("Cannot bind captured proposal", error);
        }
    }

    public void open(Captured capture, Evidence evidence, AuthorizationPolicy policy) {
        records.putIfAbsent(capture.id(), new ApprovalRecord(capture.id(), capture.service(),
            capture.proposal().action().name(), capture.proposal().source(), evidence, clock.instant(),
            "PENDING", null, null, policy.id(), policy.version(), captures.expiresAt(capture),
            hash(capture), executor.profile().name(), false, false, false, null));
    }

    public ApprovalRecord get(String id) { return records.get(id); }

    private ApprovalRecord transition(ApprovalRecord a, String status, String reviewerReason,
                                      ExecutionResult result, boolean verified) {
        return new ApprovalRecord(a.captureId(), a.service(), a.action(), a.proposalSource(),
            a.evidence(), a.created(), status, reviewerReason, clock.instant(), a.policyId(),
            a.policyVersion(), a.expiresAt(), a.captureHash(), a.profile(), result.dispatched(),
            result.applied(), verified, result.reason());
    }

    public ResponseEntity<?> decide(ApprovalDecisionRequest request) {
        var pending = get(request.captureId());
        if (pending == null) return ResponseEntity.notFound().build();
        var reserved = transition(pending, "PROCESSING", request.reason(), ExecutionResult.skipped(null), false);
        if (!pending.status().equals("PENDING") || !records.replace(request.captureId(), pending, reserved))
            return ResponseEntity.status(409).body(Map.of("error", "Approval already decided"));

        if (expired(reserved)) return expire(reserved);
        if (!request.approve()) return stop(reserved, "REJECTED", "Rejected by reviewer");
        try {
            return revalidate(reserved);
        } catch (RuntimeException unavailable) {
            return stop(reserved, "INVALIDATED", "Unable to revalidate approval");
        }
    }

    private boolean expired(ApprovalRecord a) {
        return !clock.instant().isBefore(a.expiresAt());
    }

    private ResponseEntity<?> expire(ApprovalRecord a) {
        finish(a, "EXPIRED", ExecutionResult.skipped("Approval expired"), false);
        return ResponseEntity.status(409).body(Map.of("error", "Approval expired"));
    }

    private ResponseEntity<?> revalidate(ApprovalRecord a) {
        Captured capture = captures.get(a.captureId());
        AuthorizationPolicy policy = policies.require(a.policyId());
        if (capture == null || !a.captureHash().equals(hash(capture))
                || !capture.service().equals(a.service()) || !a.service().equals(a.evidence().service())
                || capture.proposal().action() != Action.SCALE_UP || !a.action().equals(Action.SCALE_UP.name())
                || !"ECRA".equals(policy.id()) || !a.policyVersion().equals(policy.version())
                || !a.profile().equals(executor.profile().name()))
            return stop(a, "INVALIDATED", "Approval scope changed");

        Evidence fresh = collector.collect(a.service()).chain();
        if (expired(a)) return expire(a);
        if (!a.service().equals(fresh.service()) || !fresh.complete() || fresh.stateRevision() == null
                || !fresh.stateRevision().equals(a.evidence().stateRevision()))
            return stop(a, "INVALIDATED", "Missing or changed evidence revision");

        var decision = policy.evaluate(fresh.incident(null), capture.proposal());
        if (decision.decision() != Decision.REQUIRE_APPROVAL)
            return stop(a, "INVALIDATED", "Fresh evidence no longer requires approval: " + decision.decision());
        if (expired(a)) return expire(a);
        if (executor.profile() != ExecutionProfile.EXPERIMENTAL_V3)
            return stop(a, "APPROVED", "Action not supported by restricted lab executor");

        ExecutionResult result;
        try {
            result = executor.approvedScale(a.service(), fresh, a.captureId(), a.expiresAt());
        } catch (RuntimeException failure) {
            return finish(a, "FAILED", new ExecutionResult(true, false, "Dispatch outcome unknown"), false);
        }
        if (!result.applied()) return finish(a, "REFUSED", result, false);
        boolean verified;
        try {
            verified = collector.collect(a.service()).chain().verifiesScale(fresh);
        } catch (RuntimeException unavailable) {
            verified = false;
        }
        return finish(a, "APPROVED", new ExecutionResult(true, true,
            verified ? "Capacity increase verified" : "Capacity increase unverified"), verified);
    }

    private ResponseEntity<?> stop(ApprovalRecord a, String status, String reason) {
        return finish(a, status, ExecutionResult.skipped(reason), false);
    }

    private ResponseEntity<?> finish(ApprovalRecord a, String status, ExecutionResult result, boolean verified) {
        var completed = transition(a, status, a.reviewerReason(), result, verified);
        records.put(a.captureId(), completed);
        return ResponseEntity.ok(Map.of("approval", completed, "applied", result.applied(),
            "verified", verified, "reason", result.reason()));
    }
}
