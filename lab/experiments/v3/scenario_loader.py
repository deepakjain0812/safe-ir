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


# Capacity, arrivals per successful request, saturated depth and latency in ms.
# Each saturated configuration has balanced arrivals until scaling occurs.
VARIANTS = ((1, 25, 1200, 210), (1, 75, 1600, 230), (2, 100, 2000, 250),
            (2, 175, 2400, 270), (3, 250, 2800, 290))


def full_cases():
    for case in scenarios():
        for variant, (units, arrivals, depth, delay) in enumerate(VARIANTS, 1):
            for repeat in range(1, 4):
                saturated = case["condition"] == "SATURATED"
                yield dict(case, variant=variant, repeat=repeat, capacity=units,
                           arrivals=units * 100 if saturated else arrivals,
                           queueDepth=depth if saturated else 0,
                           delayMs=delay if case["condition"] == "LATENCY" else 0)


def schedule(seed, full=False):
    cases = list(full_cases()) if full else scenarios()
    rng = random.Random(seed)
    rng.shuffle(cases)
    orders = list(itertools.permutations(POLICIES)) * (len(cases) // 6)
    rng.shuffle(orders)
    return list(zip(cases, orders))
