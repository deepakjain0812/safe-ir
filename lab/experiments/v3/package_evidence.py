"""Build review-only, reproducible archives from a completed replay. Never publish."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

from .aggregate_results import aggregate
from .generate_report import report
from .matched_replay import check_identity, require
from .outcome_rubric import assess
from .scenario_loader import REGISTRY, schedule
from .workload_driver import PROBES, check_initial


def validate(design, rows):
    require(design["mode"] in ("full", "pilot"), "Unknown run mode")
    require(re.fullmatch("[0-9a-f]{40}", design["source"]), "Missing source SHA")
    require(design["registry"] == json.loads(REGISTRY.read_text()), "Registry mismatch")
    plan = schedule(design["seed"], design["mode"] == "full")
    require(design["schedule"] == [[case, list(order)] for case, order in plan], "Schedule mismatch")
    require(len(rows) == len(plan) * 3 and design["postProbes"] == PROBES, "Incomplete design")
    captures = set()
    for i, (case, order) in enumerate(plan):
        group = rows[3*i:3*i+3]
        context = group[0]["context"]
        capture = context["capture"]
        digest = capture["headers"]["x-capture-hash"]
        require(re.fullmatch("[0-9a-f]{64}", digest) and digest not in captures, "Invalid capture")
        captures.add(digest)
        require(capture["headers"]["x-proposer-id"] == "fixed", "Unexpected proposer")
        check_initial(case, context["initial"], context["initialProbes"])
        for position, (policy, row) in enumerate(zip(order, group), 1):
            require(row["status"] == "complete" and row["position"] == position
                    and row["case"] == case and row["policy"] == policy
                    and row["context"] == context, "Unmatched or failed arm")
            check_initial(case, row["initial"], row["initialProbes"])
            check_identity(case, capture, row["execution"], policy)
            if row["execution"]["decision"] == "REQUIRE_APPROVAL":
                approval = row["review"]["approval"]
                require(approval["captureHash"] == digest and approval["captureId"] == capture["captureId"],
                        "Unmatched approval")
            require(len(row["postProbes"]) == PROBES, "Missing post probes")
            require(assess(case, row) == row["score"], "Rubric mismatch")


def manifest(files):
    return "".join(f"{hashlib.sha256(data).hexdigest()}  {name}\n"
                   for name, data in sorted(files.items())).encode()


def archive(path, files):
    # Fixed metadata and order make repeat packaging of identical input byte-stable.
    payload = dict(files, SHA256SUMS=manifest(files))
    with zipfile.ZipFile(path, "x") as out:
        for name, data in sorted(payload.items()):
            info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            out.writestr(info, data)
    with zipfile.ZipFile(path) as saved:
        require(saved.namelist() == sorted(payload), "Unexpected archive entries")
        require(saved.read("SHA256SUMS") == manifest({n: saved.read(n) for n in files}),
                "Archive verification failed")


def package(run, destination):
    raw = {name: (run / name).read_bytes() for name in
           ("design.json", "arms.json", "summary.json", "report.md")}
    design, rows = json.loads(raw["design.json"]), json.loads(raw["arms.json"])
    validate(design, rows)
    require(json.loads(raw["summary.json"]) == aggregate(rows), "Aggregate mismatch")
    require(raw["report.md"].decode() == report(rows), "Report mismatch")
    sha = design["source"]
    source = subprocess.check_output(["git", "archive", "--format=tar", "--prefix=safe-ir/", sha])
    for name in ("tests", "application", "lab", "restart", "capacity", "approval", design["mode"]):
        data = (run.parent / (name + ".log")).read_bytes()
        require(data.strip(), "Empty log " + name)
        if name in ("application", "lab"):
            require(b"BUILD SUCCESS" in data, "Java tests did not pass")
        if name == "tests":
            require(data.strip().endswith(b"OK"), "Python tests did not pass")
        raw["logs/" + name + ".log"] = data
    raw["SOURCE_SHA"] = (sha + "\n").encode()
    destination.mkdir(parents=True, exist_ok=False)
    software = destination / "safe-ir-source.tar"
    software.write_bytes(source)
    evidence = destination / "safe-ir-evidence.zip"
    archive(evidence, raw)
    (destination / "SHA256SUMS").write_bytes(manifest({software.name: source,
                                                       evidence.name: evidence.read_bytes()}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("run", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    package(args.run, args.destination)
