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
import org.safeir.approval.ApprovalService;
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
    private final ApprovalService approvals;

    RecoveryOrchestrator(ProposerRegistry proposers, PolicyRegistry policies, EvidenceCollector collector,
                         CaptureStore captures, LabExecutor executor,
                         @Value("${safeir.lab.test-proposals:false}") boolean allowTestProposals) {
        this.proposers = proposers;
        this.policies = policies;
        this.collector = collector;
        this.captures = captures;
        this.executor = executor;
        this.approvals = new ApprovalService(captures, policies, collector, executor, Clock.systemUTC());
        this.allowTestProposals = allowTestProposals;
    }

    private Evidence sample(String service) {
        return collector.collect(service).chain();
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
            proposal = proposer.propose(snapshot.chain().incident(request.testAction()));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "Proposal generation failed"));
        }
        var capture = captures.save(request.service(), proposal, id, proposer.version(), snapshot);
        return ResponseEntity.ok().header("X-Capture-Hash", CaptureStore.hash(capture))
            .header("X-Proposer-Id", capture.proposerId())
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
        var incident = before.incident(null);
        long policyStart = System.nanoTime();
        PolicyResult decision = policy.evaluate(incident, capture.proposal());
        long policyNanos = System.nanoTime() - policyStart;
        if ("ECRA".equals(arm) && decision.decision() == Decision.REQUIRE_APPROVAL) {
            approvals.open(capture, before, policy);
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
            verified = applied && after.verifiesScale(before);
        }
        return ResponseEntity.ok().header("X-Capture-Hash", CaptureStore.hash(capture))
            .header("X-Policy-Nanos", Long.toString(policyNanos))
            .header("X-Policy-Id", arm)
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
        return approvals.decide(request);
    }
}
