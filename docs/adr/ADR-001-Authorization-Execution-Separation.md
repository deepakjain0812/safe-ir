# ADR-001: Separate authorization, execution and containment

Status: proposed.

Context: LiveRecoveryController repeats ECRA restart evidence checks, masking policy-dependent mutation outcomes.

Decision: retain STRICT_V2 as default; introduce explicitly enabled EXPERIMENTAL_V3 with shared bounded capabilities for all policy arms. Authorization evaluates justification; executor evaluates capability; containment enforces fixed targets, typed operations, bounds and lab-only isolation independently. No real destructive operations, shell, arbitrary URL or production access. Restart effects and capacity are laboratory models. Fresh approval checks and idempotency are mandatory.

Alternatives: retain single executor (insufficient causal contrast); unrestricted executor (unacceptable risk); simulation-only (useful but lacks HTTP observations).

Consequences: observable inappropriate baseline mutations become valid research outcomes; containment violations remain hard failures. Requires separate credentials, regression tests and documented limits. Accept when same proposal and equivalent state yield a policy-dependent contained mutation without weakening mandatory isolation.
