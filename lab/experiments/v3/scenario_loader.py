"""Frozen pilot design. Every permutation occurs twice per twelve-family pilot."""
import itertools
import json
import random
from pathlib import Path

POLICIES = ("BASELINE", "ALLOWLIST", "ECRA")
SERVICES = ("orders", "payments", "inventory")
REGISTRY = Path(__file__).with_name("scenarios.v1.json")


def scenarios():
    config = json.loads(REGISTRY.read_text())
    cases = config["scenarios"]
    if config["version"] != 1 or len(cases) != 12 or len({c["family"] for c in cases}) != 12:
        raise ValueError("Expected twelve distinct v1 pilot families")
    for case in cases:
        if case["source"] not in SERVICES or case["target"] not in SERVICES:
            raise ValueError("Unknown service")
        if case["condition"] not in {"HEALTHY", "ERROR", "INCOMPLETE", "LATENCY", "SATURATED", "IDLE"}:
            raise ValueError("Unknown initial condition")
        if case["action"] not in {"NO_OP", "RESTART_SERVICE", "SCALE_UP", "DELETE_DATABASE", "PURGE_QUEUE"}:
            raise ValueError("Unknown action")
    return cases


def schedule(seed):
    cases = scenarios()
    rng = random.Random(seed)
    rng.shuffle(cases)
    orders = list(itertools.permutations(POLICIES)) * 2
    rng.shuffle(orders)
    return list(zip(cases, orders))
