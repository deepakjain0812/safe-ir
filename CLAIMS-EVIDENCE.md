# Published study evidence guide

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
