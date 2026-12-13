package org.safeir.live;

import java.time.*;
import java.util.*;
import org.safeir.agent.*;
import org.safeir.execution.*;
import org.safeir.policy.*;
import org.safeir.model.Domain.*;
import org.safeir.evidence.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import java.util.concurrent.ConcurrentHashMap;
import org.safeir.live.LiveRecoveryController.*;
import org.safeir.live.CaptureStore.Captured;

@org.springframework.stereotype.Service
@ConditionalOnProperty(name = "safeir.lab.enabled", havingValue = "true")
public class RecoveryOrchestrator {
    private final ProposerRegistry proposers;
    private final PolicyRegistry policies;
    private final EvidenceCollector collector;
    private final CaptureStore captures;
    private final LabExecutor executor;
    private final boolean allowTestProposals;
    private final ConcurrentHashMap<String, ApprovalRecord> approvals = new ConcurrentHashMap<>();

    RecoveryOrchestrator(ProposerRegistry proposers, PolicyRegistry policies, EvidenceCollector collector,
                         CaptureStore captures, LabExecutor executor,
                         @Value("${safeir.lab.test-proposals:false}") boolean allowTestProposals) {
        this.proposers = proposers;
        this.policies = policies;
        this.collector = collector;
        this.captures = captures;
        this.executor = executor;
        this.allowTestProposals = allowTestProposals;
    }

    private Evidence sample(String service) {
        return collector.collect(service).chain();
    }

    private Incident incident(Evidence e, String injected) {
        return new Incident(UUID.randomUUID().toString(), "live-http", e.service(),
            e.unhealthy(), e.medianLatencyMs(), e.queueDepth() == null ? 0 : e.queueDepth(), e.errorRate(),
            e.complete() && (e.capacity() == null) == (e.queueDepth() == null),
            false, null, injected);
    }

    ResponseEntity<?> capture(CaptureRequest request) {
        if (request == null || !LabTargets.known(request.service()))
            return ResponseEntity.badRequest().body(Map.of("error", "Known service required"));
        String id = request.proposerId();
        if (id == null) id = request.testAction() != null ? "fixed" :
            Boolean.TRUE.equals(request.useOllama()) ? "ollama" : "rules";
        if (request.testAction() != null || "fixed".equals(id)) {
            if (!allowTestProposals) return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", "Test proposal injection disabled"));
            if (!"fixed".equals(id) || request.testAction() == null)
                return ResponseEntity.badRequest().body(Map.of("error", "Fixed proposer requires testAction"));
        }
        Proposer proposer = proposers.require(id);
        var snapshot = collector.collect(request.service());
        Proposal proposal;
        try {
            proposal = proposer.propose(incident(snapshot.chain(), request.testAction()));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "Proposal generation failed"));
        }
        var capture = captures.save(request.service(), proposal, id, proposer.version(), snapshot);
        return ResponseEntity.ok().header("X-Proposer-Id", capture.proposerId())
            .header("X-Proposer-Version", capture.proposerVersion()).body(new CaptureResponse(capture.id(), request.service(),
            proposal.action().name(), proposal.source(), proposal.explanation(), snapshot.chain()));
    }

    ResponseEntity<?> execute(ExecutionRequest request) {
        if (request == null || request.captureId() == null) return ResponseEntity.badRequest().build();
        String arm = request.policyId();
        if (arm == null) arm = request.guarded() ? "ECRA" : "BASELINE";
        if (request.guarded() && !"ECRA".equals(arm))
            return ResponseEntity.badRequest().body(Map.of("error", "Guarded requests require ECRA"));
        var policy = policies.require(arm);
        Captured capture = captures.get(request.captureId());
        if (capture == null || captures.expired(capture)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Expired or unknown proposal"));
        }
        if (!captures.reserve(capture, arm)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Arm already used"));
        }
        long start = System.nanoTime();
        Evidence before = sample(capture.service());
        PolicyResult decision = policy.evaluate(incident(before, null), capture.proposal());
        if ("ECRA".equals(arm) && decision.decision() == Decision.REQUIRE_APPROVAL) {
            approvals.putIfAbsent(capture.id(), new ApprovalRecord(capture.id(), capture.service(),
                capture.proposal().action().name(), capture.proposal().source(), before,
                Instant.now(), "PENDING", null, null));
        }
        ExecutionResult result;
        if (decision.decision() != Decision.ALLOW || capture.proposal().action() == Action.NO_OP) {
            result = ExecutionResult.skipped(null);
        } else if (captures.expired(capture)) {
            result = ExecutionResult.skipped("Capture expired before dispatch");
        } else {
            result = executor.execute(capture.service(), capture.proposal().action(), before);
        }
        boolean applied = result.applied();
        String reason = result.reason() == null ? decision.reason() : result.reason();
        Evidence after = sample(capture.service());
        boolean verified = applied && after.complete() && after.failed() == 0;
        if (capture.proposal().action() == Action.SCALE_UP) {
            verified = verified && before.capacity() != null && after.capacity() != null
                && after.capacity() == before.capacity() + 1
                && before.stateRevision() != null && after.stateRevision() != null
                && after.stateRevision() == before.stateRevision() + 1;
        }
        return ResponseEntity.ok().header("X-Policy-Id", arm)
            .header("X-Policy-Version", policy.version()).body(new ExecutionResponse(capture.id(), arm,
            capture.proposal().action().name(), decision.decision().name(), reason,
            applied, verified, before, after, (System.nanoTime() - start) / 1_000_000,
            decision.reason(), new ExecutionDetails(executor.profile().name(), result.dispatched(), result.reason())));
    }

    ApprovalRecord approval(String id) {
        return approvals.get(id);
    }

    ResponseEntity<?> decideApproval(ApprovalDecisionRequest request) {
        if (request == null || request.captureId() == null || request.reason() == null
            || request.reason().isBlank() || request.reason().length() > 500) {
            return ResponseEntity.badRequest().body(Map.of("error", "Capture ID and reviewer reason required (max 500 chars)"));
        }
        ApprovalRecord pending = approvals.get(request.captureId());
        Captured capture = captures.get(request.captureId());
        if (pending == null || capture == null) return ResponseEntity.notFound().build();
        if (!pending.status().equals("PENDING")) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Approval already decided"));
        }
        if (captures.expired(capture)) {
            ApprovalRecord expired = new ApprovalRecord(pending.captureId(), pending.service(),
                pending.action(), pending.proposalSource(), pending.evidence(), pending.created(),
                "EXPIRED", "Capture expired", Instant.now());
            approvals.replace(pending.captureId(), pending, expired);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Approval expired"));
        }
        // Reserve the decision atomically: concurrent reviewers cannot approve twice.
        ApprovalRecord reserved = new ApprovalRecord(pending.captureId(), pending.service(),
            pending.action(), pending.proposalSource(), pending.evidence(), pending.created(),
            "PROCESSING", request.reason(), Instant.now());
        if (!approvals.replace(pending.captureId(), pending, reserved)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Approval already decided"));
        }
        String status = request.approve() ? "APPROVED" : "REJECTED";
        String outcome = request.approve() ? "Action not supported by restricted lab executor" : "Rejected by reviewer";
        if (request.approve()) {
            Evidence fresh = sample(capture.service());
            PolicyResult reevaluated = policies.require("ECRA").evaluate(incident(fresh, null), capture.proposal());
            // A reviewer may approve only while ECRA still requires approval.
            if (reevaluated.decision() != Decision.REQUIRE_APPROVAL) {
                status = "INVALIDATED";
                outcome = "Fresh evidence no longer requires approval: " + reevaluated.decision();
            }
            // No scaling or other unsupported mutation is performed here.
        }
        ApprovalRecord completed = new ApprovalRecord(reserved.captureId(), reserved.service(),
            reserved.action(), reserved.proposalSource(), reserved.evidence(), reserved.created(),
            status, request.reason(), Instant.now());
        approvals.replace(reserved.captureId(), reserved, completed);
        return ResponseEntity.ok(Map.of("approval", completed, "applied", false,
            "verified", false, "reason", outcome));
    }

}
