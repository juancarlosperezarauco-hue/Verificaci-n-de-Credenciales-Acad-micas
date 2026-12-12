import csv
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from app.academic import FEATURES, load_model
from evaluate_academic import evaluate


class AcademicEvaluationTests(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory(); self.addCleanup(self.folder.cleanup)
        self.addCleanup(load_model.cache_clear)
        self.model = Path(self.folder.name) / "model.json"
        tree = [[1, 2, 0, 50, 100], [3, 4, 0, 25, 99], [-1, -1, -2, -2, 1],
                [-1, -1, -2, -2, 50], [-1, -1, -2, -2, 49]]
        self.model.write_text(json.dumps({"format": "academic-isolation-forest-v1", "features": list(FEATURES),
                                        "datasetKind": "institutional", "sampleSize": 100, "offset": -0.5, "trees": [tree]}))
        self.digest = hashlib.sha256(self.model.read_bytes()).hexdigest()
        self.csv = Path(self.folder.name) / "holdout.csv"

    def write(self, rows=None, fields=None):
        with self.csv.open("w", newline="") as stream:
            writer = csv.writer(stream); writer.writerow(fields or [*FEATURES, "reviewRequired"])
            writer.writerows(rows or [[30, 2, 0, 0, 0]] * 10 + [[3000, 2, 0, 0, 1]] * 10)

    def test_exact_metrics_do_not_grant_approval_or_modify_runtime(self):
        self.write(); before = dict(os.environ)
        result = evaluate(self.model, self.digest, self.csv, "institutional")
        self.assertEqual({"truePositive": 10, "falsePositive": 0, "trueNegative": 10, "falseNegative": 0}, result["confusionMatrix"])
        self.assertEqual(1, result["metrics"]["recall"])
        self.assertEqual(0, result["metrics"]["falsePositiveRate"])
        self.assertEqual("NOT_RECORDED", result["institutionalApproval"])
        self.assertFalse(result["independentHoldoutConfirmed"]); self.assertFalse(result["operationalActivation"])
        self.assertEqual(before, dict(os.environ)); self.assertNotIn("3000", json.dumps(result))

    def test_counts_errors_and_marks_synthetic_evidence(self):
        self.write([[30, 2, 0, 0, 0]] * 6 + [[3000, 2, 0, 0, 0]] * 4 + [[3000, 2, 0, 0, 1]] * 7 + [[30, 2, 0, 0, 1]] * 3)
        result = evaluate(self.model, self.digest, self.csv, "synthetic")
        self.assertEqual({"truePositive": 7, "falsePositive": 4, "trueNegative": 6, "falseNegative": 3}, result["confusionMatrix"])
        self.assertAlmostEqual(7 / 11, result["metrics"]["precision"])
        self.assertEqual("SYNTHETIC_ONLY", result["evidenceScope"]); self.assertFalse(result["operationalActivation"])

    def test_undefined_precision_is_not_fabricated(self):
        self.write([[30, 2, 0, 0, i % 2] for i in range(20)])
        result = evaluate(self.model, self.digest, self.csv, "institutional")
        self.assertIsNone(result["metrics"]["precision"]); self.assertEqual(0, result["metrics"]["recall"])
        json.dumps(result, allow_nan=False)

    def test_rejects_untrusted_digest_personal_columns_nonfinite_labels_or_one_class(self):
        self.write()
        with self.assertRaises(ValueError): evaluate(self.model, "0" * 64, self.csv, "institutional")
        for rows, fields in [
            ([[30, 2, 0, 0, 0, "PRIVATE-NAME"]] * 20, [*FEATURES, "reviewRequired", "name"]),
            ([["nan", 2, 0, 0, i % 2] for i in range(20)], None),
            ([[30, 2, 0, 0, "fraud"]] * 20, None),
            ([[30, 2, 0, 0, 0]] * 20, None),
            ([[30, 2, 0, 0, i % 2, "extra"] for i in range(20)], None),
        ]:
            self.write(rows, fields)
            with self.assertRaises(ValueError): evaluate(self.model, self.digest, self.csv, "institutional")

    def test_cli_does_not_leak_invalid_rows_or_overwrite_existing_report(self):
        self.write([["PRIVATE-INPUT", 2, 0, 0, i % 2] for i in range(20)])
        report = Path(self.folder.name) / "report.json"
        command = [sys.executable, "evaluate_academic.py", str(self.model), str(self.csv), str(report),
                   "--model-sha256", self.digest, "--dataset-kind", "institutional"]
        rejected = subprocess.run(command, capture_output=True, text=True)
        self.assertNotEqual(0, rejected.returncode); self.assertNotIn("PRIVATE-INPUT", rejected.stdout + rejected.stderr)
        self.assertFalse(report.exists()); self.write()
        self.assertEqual(0, subprocess.run(command, capture_output=True).returncode)
        original = report.read_bytes()
        self.assertNotEqual(0, subprocess.run(command, capture_output=True).returncode)
        self.assertEqual(original, report.read_bytes())
