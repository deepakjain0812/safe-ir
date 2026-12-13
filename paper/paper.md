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
date: 13 December 2026
bibliography: paper.bib
---

<!-- WORKING DRAFT: Author must confirm affiliation, funding, design rationale, complete AI history and human verification before submission. -->

# Summary

SAFE-IR is an open-source research framework for studying whether an automated incident recovery recommendation should be permitted to change a software system. An agent may suggest a response to an outage, but the suggested action is not necessarily justified by the available measurements. SAFE-IR separates the recommendation from the authorization decision and the mechanism that performs an action. Researchers can examine these stages separately and compare the same recommendation with and without an evidence-based authorization policy.

The software provides a synthetic incident simulator and a containerized laboratory with three Java microservices, a recovery controller, and Python experiment runners. It supports deterministic proposals and optional local language model inference. The laboratory records observations, proposed actions, policy decisions, applied operations and subsequent HTTP health checks. A browser dashboard illustrates selected policy and human-review scenarios. The software is intended for controlled experiments and teaching, not for managing production infrastructure.

# Statement of need

Research on automated IT operations increasingly evaluates agents that diagnose failures and recommend remediation. A recommendation that appears plausible can nevertheless be unsupported by the current state of a service. Evaluating only whether a task eventually succeeds obscures the distinction between recommendation quality, authorization quality and execution capability. Conversely, an authorization policy can reject a potentially useful action, so measuring denials alone is insufficient.

SAFE-IR targets researchers in software reliability, autonomous operations and agent safety who need a small, inspectable environment for studying these distinctions. Its principal research question is whether an explicit policy can constrain remediation proposals using observable incident evidence while making the consequences of withholding authorization measurable. The framework makes it possible to hold the proposal fixed across two experimental conditions, examine the decision independently of the model, and record whether the restricted executor actually changes the laboratory state. This is particularly useful when comparing policies without confounding their decisions with stochastic differences in generated recommendations.

# State of the field

AIOpsLab provides a broader environment for evaluating autonomous cloud agents, including workload generation, fault injection, telemetry and agent interaction [@chen2025]. Chaos Mesh provides Kubernetes-oriented fault injection and orchestration [@chaosmesh]. These tools address important experimental infrastructure needs; SAFE-IR is not intended to replace their broader capabilities.

The rationale for a separate, deliberately narrow implementation is to make the authorization boundary itself the experimental object. Rather than requiring a full cloud-agent benchmark or Kubernetes deployment, SAFE-IR exposes a small Java policy and a disposable Docker laboratory in which identical proposals can be replayed against two authorization conditions. The resulting records distinguish a policy decision from an executor decision and from measured recovery. This design also allows deterministic tests without downloading a language model. Extending an existing benchmark with the same boundary would be a reasonable alternative; SAFE-IR provides a standalone implementation for examining that boundary first. No integration with AIOpsLab or Chaos Mesh is claimed, and comparative superiority over either has not been established.

# Software design

The architecture separates a replaceable proposer, Evidence-Constrained Remediation Authorization (ECRA), a restricted executor and an external verifier. ECRA returns ALLOW, DENY or REQUIRE_APPROVAL based on the proposed operation and incident evidence. Keeping policy evaluation outside the model makes the decision inspectable and allows the same policy to be exercised with deterministic rules or model-generated proposals. The trade-off is that fixed thresholds and a limited action vocabulary are easier to test but do not capture the diversity of production environments.

The original simulator uses six predefined scenarios and a deterministic outcome oracle. This provides repeatable regression checks, but its recovery labels are simulated and the repeated inputs are not independent incident samples. The live laboratory complements this design with HTTP observations from Orders, Payments and Inventory services. The controller captures a proposal once; the experiment runner resets and reinjects a fault before each sequential replay arm. Fresh probes provide evidence for authorization and subsequent verification. The Python safety rubric uses scenario targets rather than the ECRA thresholds, although it has not been independently validated by external experts.

Both replay arms share the same restricted executor. A permitted RESTART_SERVICE operation can clear an injected fault flag on an allowlisted laboratory service; it does not restart a process or container. Scaling and destructive operations are unsupported. This restriction protects the disposable environment and permits inspection of policy decisions, but it prevents the experiment from establishing whether ECRA reduces harmful executions relative to an unrestricted baseline. The laboratory also includes a human-review lifecycle for approval-required proposals, without claiming production-grade identity or audit controls.

The implementation uses Java 21 and Spring Boot for the services and controller, Docker Compose for isolation and Python for experiment orchestration and analysis. Automated Java and Python tests and live replay workflows provide regression checks. Versioned releases and archived evidence allow researchers to identify the exact experimental materials used.

# Research impact statement

SAFE-IR has supported an author-led feasibility study published as an arXiv preprint [@jain2026]. The original synthetic study records 180 runs across six scenarios and three modes, with ten repeats per cell. These are repeated fixed inputs, not 180 independent incidents. Its evidence archive is available separately from the live pilot.

The November 19 live-model evaluation recorded actual local Ollama llama3.2:1b proposals in five fixed scenarios. Both the baseline and ECRA arms recovered three of five cases, as assessed by external HTTP probes. ECRA denied two latency-case restart proposals, and neither arm recovered those cases. Three adversarial proposals were denied by ECRA but allowed by the baseline policy; the shared executor refused all three in both arms. These results demonstrate the ability to distinguish authorization decisions from applied operations, not an observed reduction in unsafe execution or improved recovery rates.

The v0.2.0 software release [@safeirsoftware] includes a fresh controlled-proposal CI evidence package with test reports, experimental outputs and a checksum manifest. Historical synthetic and live-model evidence is linked in the repository documentation. The materials provide a concrete starting point for reproducing the policy comparisons, adding scenarios and evaluating alternative authorization rules. Independent adoption and citations have not been established. The experiments are preliminary and do not establish production safety, statistical significance or improved mean time to recovery.

# AI usage disclosure

OpenAI ChatGPT (GPT-6.2) assisted in drafting this manuscript, preparing repository documentation and release automation. Ollama-hosted Llama 3.2 models are also experimental proposal generators, distinct from AI assistance in software development. The v0.2.0 release workflow passed automated Java and Python tests, live replay checks and citation validation; these checks do not substitute for human review.

Before submission, the author must complete the inventory of AI tools and versions used throughout development, documentation and writing, specify the scope of their assistance, and personally review and validate the resulting software, references and manuscript. Human verification and responsibility for core design decisions have not yet been attested in this draft.

# Acknowledgements

Funding, institutional support and publication permissions are to be confirmed by the author before submission.

# References
