# Contributing to SAFE-IR

Thank you for your interest in SAFE-IR, an open research prototype for evidence-constrained authorization in agentic incident recovery. Contributions from researchers, developers and practitioners are welcome, including independent reproductions, negative results, bug reports and documentation improvements.

## Ways to contribute

- Report bugs, installation problems or reproducibility gaps through [GitHub Issues](https://github.com/deepakjain0812/safe-ir/issues).
- Propose new fault scenarios, telemetry inputs, policy tests, model adapters or independent verification methods.
- Improve documentation, accessibility, experiment tooling or test coverage.
- Discuss substantial architectural or experimental changes in an issue before implementing them.

For questions or support, open an issue with the relevant context. Do not include credentials, private logs, customer data or employer-confidential information.

## Development setup

Use Java 21, Maven 3.9+, Python 3.10+ and Docker with Compose v2. See the [README](README.md) and [lab guide](lab/README.md) for setup and troubleshooting. Ollama is optional.

Fork the repository, create a focused branch from main, and make small, reviewable commits.

```bash
git clone https://github.com/deepakjain0812/safe-ir.git
cd safe-ir
mvn -B -ntp clean test
mvn -B -ntp -f lab/pom.xml clean test
python3 -m unittest discover -s lab/experiments -p 'test_*.py' -v
```

For changes affecting live recovery or authorization, also run the disposable lab:

```bash
docker compose -f docker-compose.lab.yml up --build -d
python3 lab/experiments/verify_recovery.py --output lab/results/verification
python3 lab/experiments/live_policy_replay.py --output lab/results/live-policy
python3 lab/experiments/expanded_replay.py --output lab/results/expanded
docker compose -f docker-compose.lab.yml down --volumes --remove-orphans
```

Run cleanup even if a test fails. The final command removes disposable lab volumes. See the [live-policy CI workflow](.github/workflows/live-policy.yml) for the full validation sequence, including approval lifecycle tests.

## Reporting bugs and reproduction results

Include the release tag or commit SHA, operating system and architecture, relevant tool versions, exact reproduction commands, expected and observed behavior, and sanitized logs. For model-backed experiments, include model identifier, configuration and captured proposals where available. Clearly identify which checks were not run.

## Research integrity and evidence

Read [RESEARCH_PROTOCOL.md](RESEARCH_PROTOCOL.md) and [CLAIMS-EVIDENCE.md](CLAIMS-EVIDENCE.md) before changing experiment methods or reporting results.

- Keep synthetic outcomes distinct from measured HTTP recovery; do not report request processing time as MTTR.
- Distinguish controlled proposals from actual model inference and repeated fixed scenarios from independent samples.
- For matched comparisons, reset and reinject comparable faults between arms and reuse the captured proposal.
- Preserve raw results, configuration, source revision, and reproducible analysis. Report failures and limitations as well as successes.
- Do not overwrite historical evidence archives or silently change published claim ledgers. Document corrections and new evidence separately.
- Do not claim production safety, actual scaling or real service restarts from the restricted lab executor.

## Safety and security

SAFE-IR is not intended for production incident response. Keep experiments in the disposable localhost-bound lab. Preserve separation between proposal generation, ECRA authorization, restricted execution and external verification. Do not bypass authorization or expand executor privileges merely to make a test pass.

For potentially exploitable security issues, use GitHub private vulnerability reporting if enabled. Otherwise open a minimal issue requesting a private reporting channel without publishing exploit details or secrets.

## Pull requests and review

Before opening a pull request:

- Link the related issue where applicable and describe the motivation, scope and limitations.
- Follow existing Java and Python conventions; add regression tests for behavioral changes.
- Document commands run, test outcomes and any skipped checks. Update relevant documentation and evidence when behavior changes.
- Disclose material generative AI assistance in code, documentation or research analysis, including its scope and how the output was checked. Contributors remain responsible for correctness, provenance and licensing.
- Confirm that you have permission to contribute the material and that it contains no confidential information or incompatible third-party code.

Open a pull request against main. Maintainer review and passing relevant CI checks are expected before merge. Respond constructively to review feedback; keep discussions respectful and focused on technical evidence. Harassment and discriminatory behavior are not acceptable.

## License and attribution

Contributions are made under the repository's [Apache License 2.0](LICENSE). Preserve applicable copyright and attribution notices. For substantial research contributions, discuss appropriate credit and authorship based on actual contributions; a pull request does not automatically establish paper authorship.

To cite SAFE-IR, see [CITATION.cff](CITATION.cff), the [preprint](https://arxiv.org/abs/2612.05996), and the [versioned releases](https://github.com/deepakjain0812/safe-ir/releases). Identify the exact software revision and relevant evidence archive when reporting results.

For v0.3.0, [verify the archived results](docs/research/V0.3.0-REPRODUCTION.md) before comparing a new run. Cite the [software](https://doi.org/10.5281/zenodo.25336910) and [dataset](https://doi.org/10.5281/zenodo.25338071) separately.
