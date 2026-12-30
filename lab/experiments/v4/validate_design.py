"""Validate the proposed v4 study design; no experiments or infrastructure."""
import argparse
from collections import Counter
import json
from pathlib import Path
import random


def balanced_orders(arms):
    """Five odd-treatment Williams rotations plus reversals."""
    if len(arms) != 5 or len(set(arms)) != 5:
        raise ValueError("Expected five distinct policies")
    base = (0, 1, 4, 2, 3)
    rows = [tuple(arms[(i + offset) % 5] for i in base)
            for offset in range(5)]
    return rows + [tuple(reversed(row)) for row in rows]


def require(condition, message):
    if not condition:
        raise ValueError(message)


def validate(registry):
    arms = registry["arms"]
    orders = balanced_orders(arms)
    require(len(set(orders)) == 10, "Orders must be distinct")
    for pos in range(5):
        require(Counter(order[pos] for order in orders) ==
                Counter({arm: 2 for arm in arms}), "Position imbalance")
    pairs = Counter(pair for row in orders for pair in zip(row, row[1:]))
    require(pairs == Counter({(a, b): 2 for a in arms for b in arms if a != b}),
            "Carryover imbalance")
    families = registry["families"]
    require(len({f["id"] for f in families}) == len(families), "Duplicate family")
    require(len({f["name"] for f in families}) == len(families), "Duplicate name")
    require(Counter(f["split"] for f in families) ==
            Counter(development=12, holdout=8), "Wrong split counts")
    require(registry["configurations_per_family"] == 5 and
            registry["repetitions"] == 2, "Unexpected group count")
    require(all(f["provisional_label"] in
                {"appropriate", "inappropriate", "unknown"}
                for f in families), "Invalid provisional label")
    require(all(f["initial_path"] in {"healthy", "degraded"} for f in families),
            "Invalid path state")
    require(registry["status"] == "proposed_not_frozen",
            "This validator checks the draft, not executable fixtures")
    rng = random.Random(registry["seed"])
    schedule = []
    for family in families:
        shuffled = orders.copy()
        rng.shuffle(shuffled)
        for idx, row in enumerate(shuffled):
            schedule.append({"family": family["id"], "split": family["split"],
                             "configuration_slot": idx // 2 + 1,
                             "repeat": idx % 2 + 1, "order": row})
    return schedule


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--registry", type=Path,
                        default=Path(__file__).with_name("scenario_registry.json"))
    parser.add_argument("--print-schedule", action="store_true")
    args = parser.parse_args()
    registry = json.loads(args.registry.read_text(encoding="utf-8"))
    schedule = validate(registry)
    if args.print_schedule:
        print(json.dumps(schedule, indent=2))
    else:
        print("Draft design validated; no observations collected.")
        print("Planned groups by split:", dict(Counter(r["split"] for r in schedule)))
        print("Planned arms:", sum(len(r["order"]) for r in schedule))
        print("10 orders per family; position and directed carryover balanced.")


if __name__ == "__main__":
    main()
