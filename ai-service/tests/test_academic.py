import hashlib
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from pydantic import ValidationError
from app.academic import AcademicRequest, FEATURES, analyze_academic, load_model, decision


class AcademicTests(unittest.TestCase):
    def request(self):
        return AcademicRequest(features=dict(zip(FEATURES, [30, 2, 0, 0])))

    def test_unconfigured_does_not_simulate_detection(self):
        with patch.dict(os.environ, {"ACADEMIC_MODEL_FILE": "", "ACADEMIC_MODEL_SHA256": ""}):
            response = analyze_academic(self.request())
        self.assertEqual("NOT_TRAINED", response.state)
        self.assertFalse(response.anomaly)
        self.assertIsNone(response.decision)

    def test_refuses_personal_data_and_nonfinite_or_unbounded_features(self):
        for values in [{**self.request().features.model_dump(), "ci": "DEMO"},
                       {**self.request().features.model_dump(), "durationDays": float("nan")},
                       {**self.request().features.model_dump(), "missingPrerequisites": 100}]:
            with self.assertRaises(ValidationError):
                AcademicRequest(features=values)

    def model(self, kind="synthetic"):
        return {"format": "academic-isolation-forest-v1", "features": list(FEATURES), "datasetKind": kind,
                "sampleSize": 100, "offset": -0.5, "trees": [[[-1, -1, -2, -2, 100]]]}

    def run_model(self, model, extra=None, digest=None):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "model.json"
            raw = json.dumps(model).encode(); path.write_bytes(raw)
            with patch.dict(os.environ, {"ACADEMIC_MODEL_FILE": str(path), "ACADEMIC_MODEL_SHA256": digest or hashlib.sha256(raw).hexdigest(), "ACADEMIC_MODEL_APPROVED": "false", **(extra or {})}):
                return analyze_academic(self.request())

    def test_synthetic_and_unvalidated_models_cannot_raise_operational_alerts(self):
        result = self.run_model(self.model(), {"ACADEMIC_MODEL_APPROVED": "true", "ACADEMIC_MODEL_VALIDATION_REF": "demo"})
        self.assertEqual("SYNTHETIC_MODEL", result.state); self.assertFalse(result.anomaly)
        self.assertEqual("UNVALIDATED_MODEL", self.run_model(self.model("institutional")).state)

    def test_rejects_modified_digest_and_cyclic_model(self):
        from fastapi import HTTPException
        with self.assertRaises(HTTPException):
            self.run_model(self.model(), digest="0" * 64)
        model = self.model(); model["trees"] = [[[0, 0, 0, 20, 100]]]
        with self.assertRaises(HTTPException):
            self.run_model(model)

    def test_json_inference_matches_actual_sklearn_model(self):
        try:
            import sklearn
        except ImportError:
            if os.getenv("ACADEMIC_TRAINING_TEST") == "true":
                raise
            self.skipTest("Offline training dependencies are covered in the dedicated integration CI job")
        from train_academic import train
        rows = [dict(zip(FEATURES, [20 + i % 50, i % 15, i % 2, 0])) for i in range(300)]
        model, estimator = train(rows, "synthetic")
        for values in [[30, 2, 0, 0], [3000, 3000, 40, 3000], [21, 0, 1, 0]]:
            self.assertAlmostEqual(float(estimator.decision_function([values])[0]), decision(model, values), places=10)
        result = self.run_model(model)
        self.assertEqual("SYNTHETIC_MODEL", result.state)
