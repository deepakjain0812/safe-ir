# Claims and evidence

## v0.3.0 full evaluation

The [software](https://doi.org/10.5281/zenodo.25336910) and [dataset](https://doi.org/10.5281/zenodo.25338071) archive the [GitHub evaluation](https://github.com/deepakjain0812/safe-ir/actions/runs/49675416937) at `0526b6d`. Its 540 scores match the earlier Phase 6 study at `5082d22`. Capture IDs, timings and file hashes are specific to each run.

[Verify the separate archives](docs/research/V0.3.0-REPRODUCTION.md) before using these counts. The [protocol](RESEARCH_PROTOCOL.md) defines the denominators. Each column names a field in summary.json under the indicated policy.

| Policy | mutated | inappropriateMutation / scored | falseAuthorization / inappropriate | falseDenial / appropriate | recovered / degraded |
| --- | ---: | ---: | ---: | ---: | ---: |
| BASELINE | 135 | 75/180 | 105/105 | 0/75 | 90/105 |
| ALLOWLIST | 135 | 75/180 | 75/105 | 0/75 | 90/105 |
| ECRA | 60 | 15/180 | 15/105 | 0/75 | 45/105 |

- In arms.json group by policy and case.family and sum score.inappropriateMutation. All 15 ECRA errors were dependency_upstream. Restarting Orders left the Inventory fault in place.
- Compare score.recovered within matched groups. ECRA had 15 fewer recoveries in each of latency_only, incomplete_telemetry and stale_approval relative to either comparator. Rubric appropriateness and initial degradation classify different things despite two totals of 105.
- In summary.json baseline refused = 30 reflects executor refusals after authorization. ECRA approvalRequired = 30, invalidated = 15 and pending = 0. Invalidation after a state change is separate from initial denial. Each policy recorded zero failed, skipped and violation entries. These checks cannot establish real-world safety.

## Published study evidence guide

This guide covers the original v0.1.0 synthetic study. The [current paper](https://arxiv.org/abs/2612.05996) also reports a separate v0.2.0 live-lab pilot. For that pilot, see the [live evidence archive](https://doi.org/10.5281/zenodo.24373944) and the [method and limitations](research-audit/LIVE-MODEL-REVIEW.md).

| Claim group | Evidence |
|---|---|
| Experimental design and scenario counts | [Historical results](research-audit/results/historical.json), original ZIP member `safe-ir-supplement/results-offline/runs.csv` |
| Recovery, unsafe action, approval, denial and unresolved outcomes by mode | [Machine-readable ledger](PAPER-NUMBERS.csv), JSON pointers identify each exact count |
| Unit test counts | Original ZIP members under `safe-ir-supplement/test-reports/TEST-*.xml` |
| Reported HTTP checks | Original ZIP member `safe-ir-supplement/smoke-check.txt`; this is a reported check count, not a new execution |
| Fixed policy/scenario constants and external study references | [Audit configuration](osaudit.toml), with source citations; not measured outcomes |

[Extraction instrument](research-audit/extract_evidence.py) checks the original ZIP checksum and recounts deterministic outcomes. Repeats are not independent samples. RULES and UNGUARDED share the same proposal generator offline. Recovery is a synthetic oracle, not measured restoration.

The ledger includes both historical synthetic and live-lab result fields; the table above maps only the synthetic claims. The ledger is not an exhaustive transcription of every number in the paper. See the audit configuration for non-outcome numerical values.

[Original evidence archive](research-audit/inputs/safe-ir-supplement.zip) · [Audit reproduction](research-audit/README.md)

## Scenario-level interpretation

The two baseline modes report the same synthetic outcomes. Three of the five baseline-labelled recoveries are lost with ECRA: latency_spike and queue_backlog are held for approval, and missing_telemetry is denied (its baseline recovery was also unsafe). The unsafe_proposal case is unresolved in both arms. false_alert is a successful no-op rather than service restoration. See the [original CSV](research-audit/inputs/original/results-offline/runs.csv) and [README scenario table](README.md#interpretation-of-the-original-scenario-outcomes).
