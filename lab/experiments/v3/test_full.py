from collections import Counter
from unittest import TestCase

from .scenario_loader import schedule


class FullDesignTest(TestCase):
    def test_full_matrix(self):
        plan = schedule(314159, full=True)
        self.assertEqual(180, len(plan))
        self.assertEqual(180, len({(c["family"], c["variant"], c["repeat"]) for c, _ in plan}))
        self.assertEqual(set(Counter(order for _, order in plan).values()), {30})
        self.assertEqual(Counter(c["family"] for c, _ in plan).most_common()[0][1], 15)
        for case, _ in plan:
            self.assertLess(case["capacity"], 4)
            self.assertLessEqual(case["arrivals"], case["capacity"] * 100)
            if case["condition"] == "SATURATED":
                self.assertEqual(case["arrivals"], case["capacity"] * 100)
                self.assertGreater(case["queueDepth"], 1000)
            if case["condition"] == "LATENCY":
                self.assertGreaterEqual(case["delayMs"], 200)
