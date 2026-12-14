import json
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
import zipfile

from .package_evidence import archive, manifest, validate
from .scenario_loader import REGISTRY, schedule


class EvidenceTests(TestCase):
    def test_deterministic_archive_and_no_overwrite(self):
        with TemporaryDirectory() as root:
            a, b = Path(root) / "a.zip", Path(root) / "b.zip"
            files = {"raw.json": b"[]", "logs/test.log": b"OK"}
            archive(a, files)
            archive(b, dict(reversed(list(files.items()))))
            self.assertEqual(a.read_bytes(), b.read_bytes())
            with zipfile.ZipFile(a) as z:
                self.assertEqual(z.read("SHA256SUMS"), manifest(files))
            with self.assertRaises(FileExistsError):
                archive(a, files)
            self.assertNotEqual(manifest(files), manifest(dict(files, extra=b"x")))

    def test_missing_arms_cannot_be_packaged(self):
        design = {"source": "1" * 40, "seed": 42, "mode": "full", "postProbes": 30,
                  "registry": json.loads(REGISTRY.read_text()),
                  "schedule": json.loads(json.dumps(schedule(42, True)))}
        with self.assertRaisesRegex(ValueError, "Incomplete design"):
            validate(design, [])
        design["schedule"].pop()
        with self.assertRaisesRegex(ValueError, "Schedule mismatch"):
            validate(design, [])
