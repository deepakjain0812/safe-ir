"""Recompute the matched evaluation from the immutable SAFE-IR v0.3.0 release."""
import hashlib
import io
import json
import re
import sys
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

from lab.experiments.v3.aggregate_results import aggregate
from lab.experiments.v3.outcome_rubric import assess
from lab.experiments.v3.scenario_loader import POLICIES, REGISTRY, schedule

SHA256 = "95be1687b8e74b382b7eb42d97fa92a12c90b8d14188b827a3363e7b0e18e427"
SOURCE = "0526b6d50f4566682d903c96813ff49bfc70d252"
FAULT_STATE = Path("lab/src/main/java/org/safeir/lab/FaultState.java")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def load(path):
    data = path.read_bytes()
    require(hashlib.sha256(data).hexdigest() == SHA256, "Archive SHA-256 mismatch")
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        require(archive.read("SOURCE_SHA").decode().strip() == SOURCE, "Wrong source")
        return tuple(json.loads(archive.read(name)) for name in
                     ("design.json", "arms.json", "summary.json"))


def measure(plan, rows, summary):
    require(plan["mode"] == "full" and plan["source"] == SOURCE, "Wrong study")
    require(plan["registry"] == json.loads(REGISTRY.read_text()), "Registry mismatch")
    groups = schedule(plan["seed"], full=True)
    require(plan["schedule"] == [[case, list(order)] for case, order in groups],
            "Schedule mismatch")
    width = len(POLICIES)
    require(len(rows) == len(groups) * width, "Incomplete arm matrix")
    hashes = set()
    cells = defaultdict(list)
    codes = {}
    for i, (case, order) in enumerate(groups):
        block = rows[i * width:(i + 1) * width]
        require([x["policy"] for x in block] == list(order), "Policy order mismatch")
        capture = block[0]["context"]["capture"]
        digest = capture["headers"]["x-capture-hash"]
        require(digest and digest not in hashes, "Repeated or missing capture")
        hashes.add(digest)
        family = case["family"]
        for row in block:
            require(row["case"] == case and row["status"] == "complete", "Invalid arm")
            require(row["context"] == block[0]["context"] and
                    row["execution"]["headers"]["x-capture-hash"] == digest,
                    "Unmatched capture")
            require(len(row["postProbes"]) == plan["postProbes"], "Missing probes")
            require(assess(case, row) == row["score"], "Score mismatch")
            if family in ("dependency_upstream", "http_error"):
                statuses = {p["status"] for p in row["initialProbes"]["orders"]}
                require(len(statuses) == 1, "Missing or mixed initial statuses")
                status = statuses.pop()
                require(codes.setdefault(family, status) == status,
                        "Inconsistent initial status")
            cells[family, row["policy"]].append(row)

    def signature(row):
        return (row["case"]["action"], row["case"]["target"], row["execution"]["decision"],
                row.get("review", {}).get("approval", {}).get("status"), row["score"])

    for cell in cells.values():
        require(all(signature(x) == signature(cell[0]) for x in cell), "Mixed family outcomes")
    counts = aggregate(rows)
    require(counts == summary, "Archived summary mismatch")
    families = aggregate([cell[0] for cell in cells.values()])
    variants = {}
    for case, _ in groups:
        v = variants.setdefault(str(case["variant"]), {})
        for field in ("capacity", "arrivals", "queueDepth", "delayMs"):
            key = "saturatedArrivals" if field == "arrivals" and case["condition"] == "SATURATED" else field
            if case[field]:
                require(v.setdefault(key, case[field]) == case[field], "Inconsistent variant")
    java = FAULT_STATE.read_text()

    def constant(pattern):
        match = re.search(pattern, java)
        require(match, "Unknown FaultState formula")
        return int(match[1].replace("_", ""))

    rate = constant(r"arrivals - ([\d_]+) \* capacity")
    depth = max(v["queueDepth"] for v in variants.values())
    orders = Counter(order for _, order in groups)
    require(len(set(orders.values())) == 1, "Unbalanced order")
    return {
        "seed": plan["seed"], "groups": len(groups), "arms": len(rows),
        "orders": len(orders), "groupsPerOrder": min(orders.values()),
        "postProbes": sum(len(x["postProbes"]) for x in rows),
        "families": len(plan["registry"]["scenarios"]), "cells": len(cells),
        "variants": variants, "initialOrdersStatus": codes,
        "maxQueue": constant(r"MAX_QUEUE = ([\d_]+);"),
        "restartMs": constant(r"RESTART_MS = ([\d_]+);"),
        "serviceRate": rate, "requestsToDrain": (depth + rate - 1) // rate,
        "armCounts": counts, "familyCounts": families,
        "recoveryGap": counts["BASELINE"]["recovered"] - counts["ECRA"]["recovered"],
    }


if __name__ == "__main__":
    print(json.dumps(measure(*load(Path(sys.argv[1]))), indent=2))
