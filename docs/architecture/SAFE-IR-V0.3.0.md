# SAFE-IR v0.3.0 architecture proposal

Status: proposed; no implementation or experimental results implied.

## Problem and scope
The v0.2 live controller duplicates ECRA's health/error evidence check in the executor. Baseline and ECRA can therefore differ in authorization yet produce identical mutations. Separate policy, execution capability and mandatory containment. Preserve v0.2 artifacts and default behavior.

## Architecture
```mermaid
flowchart TD
 A[Scenario orchestrator] --> B[Evidence collector]
 B --> C[Proposer registry]
 C --> D[Immutable captured proposal]
 D --> E[Policy registry]
 E --> F[Decision and approval coordinator]
 F --> G[Mandatory containment]
 G --> H[Lab executor]
 H --> I[External verifier]
```
Each policy arm runs separately from equivalent initial state. Baseline, action allowlist and ECRA share the same executor profile. Denials never dispatch; approvals require fresh evidence.

## Java change map
Under src/main/java/org/safeir:
- agent/Proposer.java, ProposerRegistry.java, FixedProposalAgent.java: new; adapt RuleBasedAgent and OllamaAgent. Preserve useOllama compatibility; registered IDs only.
- policy/AuthorizationPolicy.java, PolicyRegistry.java, BaselinePolicy.java, ActionAllowlistPolicy.java: new; adapt EcraPolicyEngine without changing its existing rules initially.
- evidence/EvidenceCollector.java, EvidenceSnapshot.java, HttpEvidenceCollector.java: extract sampling from LiveRecoveryController. Store raw samples, timestamps, state revision, local vs chain health, nullable queue/capacity metrics; distinguish missing from zero.
- execution/LabExecutor.java, ExecutionResult.java, ExecutionProfile.java, ContainmentGuard.java, StrictLabExecutor.java, ExperimentalLabExecutor.java: new. Separate policy reason, dispatch, refusal, applied effect and verification.
- live/RecoveryOrchestrator.java, CaptureStore.java: extract coordination and immutable capture; preserve existing REST contracts and default STRICT_V2.
- approval/ApprovalService.java: extract atomic state transitions, bind approval to action, target, policy version, capture and expiry. Re-evaluate fresh evidence; denial or changed scope stops execution. Use revision checks to prevent stale dispatch and idempotency keys to prevent duplicate mutation.
- model/Domain.java: extend through compatible versioned records; preserve synthetic experiment semantics.

## Lab change map
Under lab/src/main/java/org/safeir/lab: extend FaultState and LabController with bounded restart interruption, restart count, capacity and backlog model; split FaultAdminController setup/reset from new LabRemediationController typed operations; add LabMetrics. Separate setup and execution credentials. No arbitrary URLs, shell, Docker socket, production credentials or real destructive actions. Fixed lab targets, bounded parameters, explicit EXPERIMENTAL_V3 startup opt-in; request cannot enable profile. Maintain localhost bindings and container hardening; verify isolation and deny external targets. Optional model inference stays separate from mutation authority.

STRICT_V2 preserves existing behavior. EXPERIMENTAL_V3 permits observable contained unnecessary restart effects and bounded simulated capacity increases without copying ECRA thresholds. PURGE_QUEUE and DELETE_DATABASE always refused by live executor. No actual process restart or cloud scaling claimed.

## Compatibility and verification
Existing endpoints and regression workflows must pass. New policy/proposer registration requires no controller edit. Record policy ID/version, executor profile, capture hash, state revision, approval and external verification. Tests cover unknown targets, unsupported actions, expiry, duplicate requests, concurrent approval, stale revisions and disabled profile. No favorable efficacy result required for release.
