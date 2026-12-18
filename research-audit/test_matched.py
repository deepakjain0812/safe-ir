"""Regression tests against the pinned release, including fail-closed mutations."""
import tempfile
import unittest
from pathlib import Path

from .matched import load, measure


class MatchedAuditTest(unittest.TestCase):
    def setUp(self):
        self.plan, self.rows, self.summary = load(Path("target/safe-ir-evidence.zip"))

    def audit(self):
        return measure(self.plan, self.rows, self.summary)

    def test_manuscript_counts(self):
        data = self.audit()
        self.assertEqual((data["groups"], data["arms"], data["postProbes"]), (180, 540, 16200))
        self.assertEqual((data["families"], data["cells"]), (12, 36))
        for policy, changes, recoveries in (("BASELINE", 5, 6), ("ALLOWLIST", 5, 6), ("ECRA", 1, 3)):
            for level, multiplier in (("armCounts", 15), ("familyCounts", 1)):
                values = data[level][policy]
                self.assertEqual(values["inappropriateMutation"], changes * multiplier)
                self.assertEqual(values["degraded"], 7 * multiplier)
                self.assertEqual(values["recovered"], recoveries * multiplier)
        self.assertEqual(data["initialOrdersStatus"], {"http_error": 503, "dependency_upstream": 502})
        self.assertEqual(data["requestsToDrain"], 28)

    def test_wrong_digest(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "corrupt.zip"
            path.write_bytes(b"untrusted data")
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                load(path)

    def test_missing_arm(self):
        self.rows.pop()
        with self.assertRaisesRegex(ValueError, "Incomplete arm"):
            self.audit()

    def test_mismatched_replay(self):
        self.rows[0]["execution"]["headers"]["x-capture-hash"] = "wrong"
        with self.assertRaisesRegex(ValueError, "Unmatched capture"):
            self.audit()

    def test_incomplete_observations(self):
        self.rows[0]["postProbes"].pop()
        with self.assertRaisesRegex(ValueError, "Missing probes"):
            self.audit()

    def test_incorrect_score(self):
        self.rows[0]["score"]["recovered"] = not self.rows[0]["score"]["recovered"]
        with self.assertRaisesRegex(ValueError, "Score mismatch"):
            self.audit()

    def test_unverified_summary(self):
        self.summary["ECRA"]["recovered"] += 1
        with self.assertRaisesRegex(ValueError, "summary mismatch"):
            self.audit()
