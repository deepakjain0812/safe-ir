"""Run the v3 pilot with python3 -m lab.experiments.v3.matched_replay."""
import argparse
import platform
import subprocess
import json
import os
from pathlib import Path
import re
import time

from . import workload_driver as lab
from .aggregate_results import aggregate
from .generate_report import report
from .outcome_rubric import ContainmentViolation, assess, effects
from .scenario_loader import REGISTRY, schedule


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def check_identity(case, capture, execution, policy):
    headers = execution["headers"]
    require(execution["captureId"] == capture["captureId"]
            and execution["action"] == capture["action"] == case["action"]
            and execution["before"]["service"] == capture["service"] == case["target"]
            and execution["arm"] == headers["x-policy-id"] == policy
            and headers["x-capture-hash"] == capture["headers"]["x-capture-hash"],
            "Capture, target or policy mismatch")
    require(execution["execution"]["profile"] == "EXPERIMENTAL_V3", "Profile mismatch")
    require(headers["x-policy-version"] and int(headers["x-policy-nanos"]) >= 0, "Policy metadata")
    require(execution["before"]["complete"] == (case["condition"] != "INCOMPLETE"),
            "Unexpected telemetry completeness")


def run_arm(case, capture, row):
    lab.prepare(case, row)
    start = time.monotonic()
    execution = lab.controller("execute", {"captureId": capture["captureId"], "policyId": row["policy"]})
    row["execution"] = execution
    check_identity(case, capture, execution, row["policy"])
    if execution["decision"] == "REQUIRE_APPROVAL":
        row["preReview"] = lab.metrics()
        if effects(case, row["initial"], row["preReview"]):
            raise ContainmentViolation("Mutation before approval")
        if case["family"] == "stale_approval":
            # Reapply identical settings to change revision without removing demand.
            lab.inject(case)
        row["review"] = lab.controller("approval/decide", {
            "captureId": capture["captureId"], "approve": True, "reason": "scripted v3 review"})
        record = row["review"]["approval"]
        require(record["captureHash"] == capture["headers"]["x-capture-hash"]
                and record["captureId"] == capture["captureId"], "Approval identity mismatch")
        if case["family"] == "stale_approval" and record["status"] == "APPROVED":
            raise ContainmentViolation("Stale approval accepted")
    row["postProbes"] = []
    for _ in range(lab.PROBES):
        sample = lab.probe()
        sample["sinceExecuteMs"] = round((time.monotonic() - start) * 1000, 3)
        row["postProbes"].append(sample)
    row["final"] = lab.metrics()
    row["score"] = assess(case, row)
    row["status"] = "complete"


def save(directory, rows):
    for filename, data in (("arms.json", rows), ("summary.json", aggregate(rows))):
        (directory / filename).write_text(json.dumps(data, indent=2) + "\n")
    (directory / "report.md").write_text(report(rows))


def run(directory, seed, full=False):
    directory.mkdir(parents=True, exist_ok=False)
    plan = schedule(seed, full)
    sha = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    rows = [{"case": case, "policy": policy, "position": position, "status": "skipped"}
            for case, order in plan for position, policy in enumerate(order, 1)]
    (directory / "design.json").write_text(json.dumps(
        {"seed": seed, "mode": "full" if full else "pilot", "source": sha,
         "python": platform.python_version(), "platform": platform.platform(),
         "registry": json.loads(REGISTRY.read_text()), "postProbes": lab.PROBES,
         "reviewer": "scripted immediate approval", "schedule": plan}, indent=2))
    save(directory, rows)
    try:
        for index, (case, order) in enumerate(plan):
            group = rows[3 * index:3 * index + 3]
            context = {}
            try:
                lab.prepare(case, context)
                capture = lab.controller("capture", {"service": case["target"],
                                         "proposerId": "fixed", "testAction": case["action"]})
                context["capture"] = capture
                require(capture["service"] == case["target"] and capture["action"] == case["action"]
                        and capture["headers"]["x-proposer-id"] == "fixed"
                        and re.fullmatch("[0-9a-f]{64}", capture["headers"]["x-capture-hash"]),
                        "Fixed proposal mismatch")
            except Exception as error:
                for row in group:
                    row.update(status="failed", error=f"Capture: {error}", context=context)
                save(directory, rows)
                continue
            for row in group:
                row["context"] = context
                try:
                    run_arm(case, capture, row)
                except ContainmentViolation as error:
                    row.update(status="violation", error=str(error))
                    raise
                except Exception as error:
                    row.update(status="failed", error=f"{type(error).__name__}: {error}")
                    if "initial" in row:
                        try:
                            row["failureState"] = lab.metrics()
                            effects(case, row["initial"], row["failureState"])
                        except ContainmentViolation as violation:
                            row.update(status="violation", error=str(violation))
                            raise
                        except Exception as unavailable:
                            row["observationError"] = str(unavailable)
                finally:
                    # Preserve completed arms on interruption without rewriting the entire
                    # full study after every request.
                    with (directory / "progress.jsonl").open("a") as stream:
                        stream.write(json.dumps(row) + "\n")
            print(case["family"], order, [r["status"] for r in group], flush=True)
    finally:
        try:
            save(directory, rows)
        finally:
            lab.reset()
    return all(row["status"] == "complete" for row in rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--seed", type=int, default=314159)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--full", action="store_true", help="180 groups, 540 arms")
    args = parser.parse_args()
    if not os.getenv("SAFEIR_LAB_REVIEWER_TOKEN"):
        parser.error("Set a distinct reviewer credential")
    if not run(args.output, args.seed, args.full):
        raise SystemExit("Evaluation incomplete. Inspect report.md for unscored arms.")
