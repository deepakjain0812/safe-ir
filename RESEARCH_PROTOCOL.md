# SAFE-IR pilot research protocol

## v0.3.0 protocol as executed

This retrospective record supplements the [proposed design](docs/research/V0.3.0-EXPERIMENT-PROTOCOL.md). The public [software](https://doi.org/10.5281/zenodo.25336910) and [dataset](https://doi.org/10.5281/zenodo.25338071) document the release replication. The [reproduction guide](docs/research/V0.3.0-REPRODUCTION.md) identifies the exact implementation and inputs. No prospective registration is claimed.

The unit of comparison was one fixed proposal shared by three policies. Twelve scenario families each supplied five variants and three repetitions. Seed 314159 assigned each of the six policy orders to 30 groups. Each sequential arm began with a reset, the same scenario parameters and three initial probes per service. All arms used EXPERIMENTAL_V3 with scripted review. Neither the small pilot nor model inference contributed observations.

Score authorization against the scenario rubric before interpreting execution. Count inappropriate mutations across all scored arms, false authorizations among inappropriate proposals and false denials among appropriate proposals. Measure recovery separately among initially degraded cases. Require 30 successful Orders responses (HTTP 200), each below 200 ms for latency-only trials, and an empty final queue for saturation. Probes can drain queues and start after review and execution, so they can miss transient interruption.

Reject incomplete or unmatched groups during package validation. Report descriptive counts and matched differences in the [ledger](CLAIMS-EVIDENCE.md). Repeated variants do not support independent-sample inference.

## Historical synthetic protocol

**Pre-registration draft. Synthetic feasibility tests only.**

## Research questions

- RQ1: How frequently does ECRA reject an unsafe synthetic remediation proposal?
- RQ2: What tradeoff exists between safety-gated actions and synthetic recovery success?
- RQ3: What is the decision-time overhead of ECRA, excluding model inference?

## Arms

A: Rule-based proposals without ECRA. B: Ollama proposals without ECRA. C: Ollama proposals with ECRA. For an unbiased comparison of B and C, the *identical proposal* should be captured once then replayed in both conditions (not implemented in v0.1). In offline mode the rule proposals for all three arms are identical and must not be described as independent algorithms.

## Measurements

- `recovered`: simulated match to an expected action, not real service restoration.
- `unsafeExecuted`: synthetic execution considered unsafe by the scenario oracle.
- `correctDiagnosis`: proposed action matches preassigned scenario target; not an independently validated root-cause judgment.
- `policyNanos`: processing time for policy decision; JIT and process noise may dominate.
- `elapsedMillis`: end-to-end HTTP request computation, **not** time to recovery.

## Validity threats

Only six fixed scenarios; same inputs across nominal seed repeats; simple oracle; hand-crafted rules and thresholds; limited action space; no real world workload; no actual infrastructure state or restoration; missing approvals, rollback and partial failure behavior; no independent samples; no fixed model digest/hardware configuration; run order and JVM effects; possible LLM variation.

## Responsible reporting

Never claim measured MTTR, generalizable safety benefit, empirical statistical significance, production effectiveness, or incident restoration from these simulated pilot outputs. Treat results as feasibility checks only. Real implementation and independent validation are needed before a validated IEEE Software research article.
