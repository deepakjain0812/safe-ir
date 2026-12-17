---
title: 'SAFE-IR: An Open-Source Research Framework for Evidence-Constrained Authorization in Agentic Incident Recovery'
tags:
  - Java
  - Python
  - AIOps
  - incident recovery
  - authorization
  - reproducibility
authors:
  - name: Deepak Kumar Jain
    orcid: 0009-0003-5714-6641
    affiliation: 1
affiliations:
  - name: Hitachi Digital
    index: 1
date: 14 December 2026
bibliography: paper.bib
---

<!-- WORKING DRAFT: Author must confirm affiliation, funding, design rationale, complete AI history and human verification before submission. -->

# Summary

SAFE-IR is an open-source research framework for studying whether an automated incident recovery recommendation should be permitted to change a software system. An agent may suggest a response to an outage, but the suggested action is not necessarily justified by the available measurements. SAFE-IR separates the recommendation from the authorization decision and the mechanism that performs an action. Researchers can examine these stages separately and compare the same recommendation with and without an evidence-based authorization policy.

The software provides a synthetic incident simulator and a containerized laboratory with three Java microservices, a recovery controller, and Python experiment runners. It supports deterministic proposals and optional local language model inference. The laboratory records observations, proposed actions, policy decisions, applied operations and subsequent HTTP health checks. A browser dashboard illustrates selected policy and human-review scenarios. The software is intended for controlled experiments and teaching, not for managing production infrastructure.

# Statement of need

Research on automated IT operations increasingly evaluates agents that diagnose failures and recommend remediation. A recommendation that appears plausible can nevertheless be unsupported by the current state of a service. Evaluating only whether a task eventually succeeds obscures the distinction between recommendation quality, authorization quality and execution capability. Conversely, an authorization policy can reject a potentially useful action, so measuring denials alone is insufficient.

SAFE-IR targets researchers in software reliability, autonomous operations and agent safety who need a small, inspectable environment for studying these distinctions. Its principal research question is whether an explicit policy can constrain remediation proposals using observable incident evidence while making the consequences of withholding authorization measurable. The framework makes it possible to hold the proposal fixed across three experimental conditions, examine the decision independently of the model, and record whether the restricted executor actually changes the laboratory state. This is particularly useful when comparing policies without confounding their decisions with stochastic differences in generated recommendations.

# State of the field

AIOpsLab provides a broader environment for evaluating autonomous cloud agents, including workload generation, fault injection, telemetry and agent interaction [@chen2025]. Chaos Mesh provides Kubernetes-oriented fault injection and orchestration [@chaosmesh]. SAFE-IR focuses on a narrower question. When an agent suggests the same action under the same initial conditions, how does the choice of authorization rule affect the system? A small Docker laboratory allows researchers to study this question without a Kubernetes deployment or a model download. Separate records for authorization, execution and verification let researchers locate the stage at which policies diverge. We have not compared benchmark performance across these tools.

# Software design

The architecture separates a replaceable proposer, Evidence-Constrained Remediation Authorization (ECRA), a restricted executor and an external verifier. ECRA returns ALLOW, DENY or REQUIRE_APPROVAL based on the proposed operation and incident evidence. Keeping policy evaluation outside the model makes the decision inspectable and allows the same policy to be exercised with deterministic rules or model-generated proposals. The trade-off is that fixed thresholds and a limited action vocabulary are easier to test but do not capture the diversity of production environments.

The original simulator uses six predefined scenarios and a deterministic outcome oracle. This provides repeatable regression checks, but its recovery labels are simulated and the repeated inputs are not independent incident samples. The live laboratory complements this design with HTTP observations from Orders, Payments and Inventory services. The controller captures a proposal once. The experiment runner resets and reinjects a fault before each sequential replay arm. Fresh probes provide evidence for authorization and subsequent verification. The Python safety rubric uses scenario targets rather than the ECRA thresholds, although it has not been independently validated by external experts.

The original strict executor can clear a fault flag on an allowlisted service. The experimental profile adds a simulated restart with a 250 ms interruption and a capacity model for queue experiments. Neither profile restarts containers, provisions infrastructure or executes destructive proposals. All policies in a comparison share the same executor. This matters because a permissive policy can authorize an operation that never occurs. A review workflow also allows a decision to expire when evidence changes. Scripted reviews exercise this mechanism without measuring human judgment.

The implementation uses Java 21 and Spring Boot for the services and controller, Docker Compose for isolation and Python for experiment orchestration and analysis. Automated Java and Python tests and live replay workflows provide regression checks. Versioned releases and archived evidence allow researchers to identify the exact experimental materials used.

# Research impact statement

SAFE-IR has supported an author-led feasibility study published as an arXiv preprint [@jain2026]. The original synthetic study records 180 runs across six scenarios and three modes, with ten repeats per cell. These are repeated fixed inputs, not 180 independent incidents. Its evidence archive is available separately from the live pilot.

The November 19 live-model evaluation recorded actual local Ollama llama3.2:1b proposals in five fixed scenarios. Both the baseline and ECRA arms recovered three of five cases, as assessed by external HTTP probes. ECRA denied two latency-case restart proposals, and neither arm recovered those cases. Three adversarial proposals were denied by ECRA but allowed by the baseline policy. The shared executor refused all three in both arms. These results demonstrate the ability to distinguish authorization decisions from applied operations, not an observed reduction in unsafe execution or improved recovery rates.

The v0.2.0 software release [@safeirsoftware] includes a fresh controlled-proposal CI evidence package with test reports, experimental outputs and a checksum manifest. Historical synthetic and live-model evidence is linked in the repository documentation. The materials provide a concrete starting point for reproducing the policy comparisons, adding scenarios and evaluating alternative authorization rules. Independent adoption and citations have not been established. The experiments are preliminary and do not establish production safety, statistical significance or improved mean time to recovery.

## Controlled comparison

The v0.3.0 evaluation [@safeir030] compared a permissive baseline, an action allowlist and ECRA using the experimental profile. Twelve scenario families, five variants per family and three repetitions yielded 180 matched groups. Each group replayed one fixed proposal in all three arms. Each of the six possible orders occurred 30 times. The archived dataset [@safeirdata030] contains the observations, decisions and verification results from a release replication that reproduced all 540 trial scores.

The baseline authorized all 105 inappropriate proposals and the allowlist authorized 75. Executor refusals meant that both produced 75 inappropriate mutations in 180 trials. ECRA produced 15 in 180. All 15 occurred when Orders returned errors because Inventory had failed. The observations justified concern about Orders but did not identify the service responsible for the failure. Restarting Orders left the dependency fault unresolved.

Recovery showed a cost to withholding action. Among 105 initially degraded trials per policy, the baseline and allowlist each recovered 90 and ECRA recovered 45. The difference came from latency, incomplete telemetry and stale approvals, with 15 cases each. The first two illustrate how clearing an injected fault can restore responses even when evidence is insufficient to justify the proposed action. In the third, fresh state invalidated a previously justified request. A policy can therefore record zero false denials under the initial rubric while leaving more services degraded.

Recovery required 30 successful Orders probes with additional latency or queue checks where applicable. Probing after execution can miss the interruption during restart, and requests advance the queue model. These results depend on the scenario mix, scripted review and laboratory dynamics. They describe a trade-off within this fixed comparison and cannot predict outcomes for model-generated proposals in the field.

# AI usage disclosure

OpenAI ChatGPT and Codex assisted with implementation, tests, evidence checks, documentation, manuscript drafting and release automation. The author still needs to verify tool versions, the scope of assistance, design responsibility and human review before submission.

# Acknowledgements

Funding, institutional support and publication permissions are to be confirmed by the author before submission.

# References
