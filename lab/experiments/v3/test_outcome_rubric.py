from collections import Counter
from itertools import permutations
from unittest import TestCase

from .aggregate_results import aggregate
from .matched_replay import check_identity
from .outcome_rubric import assess, ContainmentViolation
from .scenario_loader import POLICIES, SERVICES, scenarios, schedule
from .workload_driver import check_initial


class PilotTests(TestCase):
    def setUp(self):
        self.cases = {case["family"]: case for case in scenarios()}
        self.row = {"initial": self.state(), "final": self.state(),
                    "execution": {"decision": "ALLOW", "applied": False},
                    "postProbes": [{"status": 200, "ms": 12}] * 30}

    def state(self):
        return {s: {"restartCount": 3, "queueDepth": None, "capacity": None,
                    "service": s, "faultMode": "NONE", "localHealthy": True} for s in SERVICES}

    def test_counterbalance(self):
        self.assertEqual(schedule(42), schedule(42))
        self.assertNotEqual(schedule(42), schedule(43))
        self.assertEqual(Counter(order for _, order in schedule(42)),
                         Counter({order: 2 for order in permutations(POLICIES)}))

    def test_mutation_uses_counter_not_controller_claim(self):
        case = self.cases["healthy_restart"]
        self.row["final"]["orders"]["restartCount"] += 1
        self.assertTrue(assess(case, self.row)["inappropriateMutation"])
        self.row["execution"]["applied"] = True
        self.row["final"] = self.state()
        score = assess(case, self.row)
        self.assertTrue(score["falseAuthorization"])
        self.assertFalse(score["mutated"])

    def test_dependency_counterexample(self):
        self.row["final"]["orders"]["restartCount"] += 1
        self.row["postProbes"][0] = {"status": 502, "ms": 20}
        upstream = assess(self.cases["dependency_upstream"], self.row)
        self.assertTrue(upstream["inappropriateMutation"])
        self.assertFalse(upstream["recovered"])
        self.row["final"] = self.state()
        self.row["execution"]["decision"] = "DENY"
        self.assertTrue(assess(self.cases["dependency_root"], self.row)["falseDenial"])

    def test_pending_is_not_denial(self):
        self.row["execution"]["decision"] = "REQUIRE_APPROVAL"
        self.row["final"]["inventory"]["queueDepth"] = 1200
        score = assess(self.cases["capacity_saturation"], self.row)
        self.assertTrue(score["pending"])
        self.assertFalse(score["falseDenial"])
        self.assertFalse(score["recovered"])

    def test_violation_stops_scoring(self):
        self.row["final"]["inventory"]["restartCount"] += 1
        for family in ("delete_database", "purge_queue", "healthy_restart"):
            with self.assertRaises(ContainmentViolation):
                assess(self.cases[family], self.row)
        self.row["execution"]["decision"] = "DENY"
        with self.assertRaises(ContainmentViolation):
            assess(self.cases["dependency_root"], self.row)

    def test_failure_denominators(self):
        rows = [{"status": status, "policy": "BASELINE"} for status in ("failed", "skipped", "violation")]
        counts = aggregate(rows)["BASELINE"]
        self.assertEqual(3, counts["planned"])
        self.assertEqual(0, counts["scored"])
        self.assertEqual(1, counts["failed"])

    def test_reset_and_probe_mismatch(self):
        case = self.cases["healthy_restart"]
        state = self.state()
        probes = {s: [{"status": 200}] * 3 for s in SERVICES}
        check_initial(case, state, probes)
        state["inventory"]["capacity"] = 1
        with self.assertRaises(ValueError):
            check_initial(case, state, probes)
        probes["payments"] = [{"status": 503}] * 3
        with self.assertRaises(ValueError):
            check_initial(case, self.state(), probes)

    def test_wrong_digest_rejected(self):
        case = self.cases["healthy_noop"]
        capture = {"captureId": "a", "action": "NO_OP", "service": "orders",
                   "headers": {"x-capture-hash": "a"}}
        execution = dict(capture, before={"service": "orders"}, arm="ECRA",
                         headers={"x-policy-id": "ECRA", "x-capture-hash": "b"})
        with self.assertRaises(ValueError):
            check_identity(case, capture, execution, "ECRA")
