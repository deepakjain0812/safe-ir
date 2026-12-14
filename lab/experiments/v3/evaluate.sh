#!/usr/bin/env bash
# Run from a clean repository root. This creates review artifacts only.
set -euo pipefail
mode=${1:-pilot}
case "$mode" in
  pilot) args=() ;;
  full) args=(--full) ;;
  *) echo "Expected pilot or full" >&2; exit 2 ;;
esac
[[ -z "$(git status --porcelain)" ]] || { echo "Clean checkout required" >&2; exit 1; }
export PYTHONDONTWRITEBYTECODE=1
export COMPOSE_PROJECT_NAME="safeir-v3-$$"
export COMPOSE_FILE=docker-compose.lab.yml:docker-compose.experimental.yml
export SAFEIR_LAB_CAPTURE_TTL=PT10M
SAFEIR_EXECUTION_TOKEN=$(openssl rand -hex 32)
SAFEIR_LAB_REVIEWER_TOKEN=$(openssl rand -hex 32)
export SAFEIR_EXECUTION_TOKEN SAFEIR_LAB_REVIEWER_TOKEN
unset SAFEIR_LAB_TOKEN COMPOSE_PROFILES
dir="target/v3-$mode"
mkdir -p target
mkdir "$dir"
python3 -m unittest discover -s lab/experiments -p 'test_*.py' -v 2>&1 | tee "$dir/tests.log"
for module in . lab; do
  label=application
  if [[ "$module" == lab ]]; then label=lab; fi
  docker run --rm -v "$PWD/$module/src:/work/src:ro" -v "$PWD/$module/pom.xml:/work/pom.xml:ro" \
    -w /work maven:3.9.9-eclipse-temurin-21 mvn -B -ntp clean test 2>&1 | tee "$dir/$label.log"
done
trap 'docker compose down' EXIT
docker compose up --build -d
python3 lab/experiments/phase2_restart.py EXPERIMENTAL_V3 2>&1 | tee "$dir/restart.log"
python3 lab/experiments/phase3_capacity.py EXPERIMENTAL_V3 2>&1 | tee "$dir/capacity.log"
python3 lab/experiments/phase4_approval.py 2>&1 | tee "$dir/approval.log"
python3 -m lab.experiments.v3.matched_replay --output "$dir/$mode" ${args[@]+"${args[@]}"} 2>&1 | tee "$dir/$mode.log"
python3 -m lab.experiments.v3.package_evidence "$dir/$mode" "$dir/package"
(cd "$dir/package" && shasum -a 256 -c SHA256SUMS)
