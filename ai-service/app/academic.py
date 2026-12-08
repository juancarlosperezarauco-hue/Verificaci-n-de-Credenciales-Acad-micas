"""Bounded inference of an operator-supplied IsolationForest, without pickle or personal data.

An outlier is a reason to review evidence, never a determination of academic fraud.
Training is offline; synthetic or unvalidated models never produce operational alerts.
"""
import hashlib
import json
import math
import os
from pathlib import Path
from functools import lru_cache
from typing import Literal

from fastapi import HTTPException
from pydantic import BaseModel, ConfigDict, Field

FEATURES = ("durationDays", "delayDays", "missingPrerequisites", "outsideCalendarDays")


class Features(BaseModel):
    model_config = ConfigDict(extra="forbid", allow_inf_nan=False)
    durationDays: float = Field(ge=0, le=4000)
    delayDays: float = Field(ge=-4000, le=4000)
    missingPrerequisites: float = Field(ge=0, le=50)
    outsideCalendarDays: float = Field(ge=0, le=4000)


class AcademicRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    features: Features


class AcademicResponse(BaseModel):
    state: Literal["NOT_TRAINED", "SYNTHETIC_MODEL", "UNVALIDATED_MODEL", "MODEL_AVAILABLE"]
    modelId: str | None = None
    anomaly: bool = False
    # IsolationForest decision function, NOT a fraud probability.
    decision: float | None = None


def average_path(n):
    if n <= 1:
        return 0.0
    if n == 2:
        return 1.0
    return 2.0 * (math.log(n - 1) + 0.5772156649015329) - 2.0 * (n - 1) / n


@lru_cache(maxsize=2)
def load_model(path: str, expected: str):
    # Explicit operator-selected path and digest. Never accepts a request-supplied model or URL.
    source = Path(path)
    if source.stat().st_size > 8 * 1024 * 1024:
        raise ValueError("Model too large")
    raw = source.read_bytes()
    if hashlib.sha256(raw).hexdigest() != expected:
        raise ValueError("Unapproved model digest")
    model = json.loads(raw)
    if model.get("format") != "academic-isolation-forest-v1" or model.get("features") != list(FEATURES):
        raise ValueError("Invalid schema")
    if model.get("datasetKind") not in {"synthetic", "institutional"}:
        raise ValueError("Unknown dataset provenance")
    if not isinstance(model.get("sampleSize"), int) or not 2 <= model["sampleSize"] <= 256:
        raise ValueError("Invalid sample size")
    if not isinstance(model.get("offset"), (int, float)) or not -1 <= model["offset"] <= 0:
        raise ValueError("Invalid threshold")
    forest = model.get("trees")
    if not isinstance(forest, list) or not 1 <= len(forest) <= 128:
        raise ValueError("Invalid forest")
    for tree in forest:
        if not isinstance(tree, list) or not 1 <= len(tree) <= 511:
            raise ValueError("Invalid tree")
        seen, stack = set(), [0]
        while stack:
            node_id = stack.pop()
            if not isinstance(node_id, int) or node_id in seen or not 0 <= node_id < len(tree):
                raise ValueError("Cyclic or invalid tree")
            seen.add(node_id)
            node = tree[node_id]
            if not isinstance(node, list) or len(node) != 5:
                raise ValueError("Invalid node")
            left, right, feature, threshold, count = node
            if not isinstance(count, int) or not 1 <= count <= model["sampleSize"]:
                raise ValueError("Invalid node population")
            if not isinstance(threshold, (float, int)) or not math.isfinite(threshold):
                raise ValueError("Invalid threshold")
            if left == -1 and right == -1:
                continue
            if not isinstance(feature, int) or not 0 <= feature < 4:
                raise ValueError("Invalid feature")
            stack.extend([right, left])
        if len(seen) != len(tree):
            raise ValueError("Unreachable node")
    return model


def decision(model, values):
    total = 0.0
    for tree in model["trees"]:
        node_id, depth = 0, 0
        while tree[node_id][0] != -1:
            left, right, feature, threshold, _ = tree[node_id]
            node_id = left if values[feature] <= threshold else right
            depth += 1
        total += depth + average_path(tree[node_id][4])
    denominator = len(model["trees"]) * average_path(model["sampleSize"])
    return -(2.0 ** (-total / denominator)) - model["offset"]


def analyze_academic(request: AcademicRequest) -> AcademicResponse:
    path, expected = os.getenv("ACADEMIC_MODEL_FILE", ""), os.getenv("ACADEMIC_MODEL_SHA256", "")
    if not path or not expected:
        return AcademicResponse(state="NOT_TRAINED")
    try:
        model = load_model(path, expected)
        value = decision(model, [getattr(request.features, feature) for feature in FEATURES])
        state = "SYNTHETIC_MODEL" if model["datasetKind"] == "synthetic" else "UNVALIDATED_MODEL"
        if state == "UNVALIDATED_MODEL" and os.getenv("ACADEMIC_MODEL_APPROVED") == "true" and os.getenv("ACADEMIC_MODEL_VALIDATION_REF", "").strip():
            state = "MODEL_AVAILABLE"
        return AcademicResponse(state=state, modelId=expected, decision=value,
                                anomaly=state == "MODEL_AVAILABLE" and value < 0)
    except Exception as error:
        raise HTTPException(503, "El modelo estadístico no está disponible o no cumple el contrato.") from error
