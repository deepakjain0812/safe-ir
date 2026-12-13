# ADR-002: Pluggable proposers and authorization policies

Status: proposed.

Context: RuleBasedAgent and OllamaAgent are selected directly; ECRA is hardwired in live controller and synthetic service.

Decision: introduce Proposer and AuthorizationPolicy interfaces with stable IDs, typed inputs and outputs; register implementations through Spring dependency injection. Baseline, action allowlist and ECRA are separate policy implementations. Fixed proposer is explicitly lab-only. Reject unknown/duplicate IDs. Preserve legacy useOllama and guarded request mapping and default behavior. Capture once and replay immutable proposal across arms. No proposer receives mutation credentials.

Alternatives: hardcoded switch (simpler but requires edits for extensions); dynamically loaded arbitrary plugins (unnecessary trust and deployment complexity).

Consequences: researchers can extend compiled implementations without controller changes; registry and compatibility tests required. Record implementation/version in evidence. No claim of runtime sandboxing untrusted plugin code.
