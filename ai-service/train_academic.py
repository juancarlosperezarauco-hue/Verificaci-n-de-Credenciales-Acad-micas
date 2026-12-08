"""Offline training. CSV contains ONLY the four bounded numeric features, never CI/names.

Usage: python train_academic.py features.csv model.json --dataset-kind synthetic
Real institutional datasets need permission, representative evaluation and human approval.
"""
import argparse
import csv
import hashlib
import json
from datetime import datetime, timezone
from pathlib import Path
from app.academic import FEATURES, Features


def train(rows, kind):
    from sklearn.ensemble import IsolationForest
    if not 100 <= len(rows) <= 100_000 or kind not in {"synthetic", "institutional"}:
        raise ValueError("100–100000 rows and explicit dataset kind are required")
    data = [[getattr(Features.model_validate(row), feature) for feature in FEATURES] for row in rows]
    estimator = IsolationForest(n_estimators=64, max_samples=min(256, len(data)), contamination="auto", random_state=42, n_jobs=1).fit(data)
    trees = []
    for item in estimator.estimators_:
        tree = item.tree_
        trees.append([[int(tree.children_left[i]), int(tree.children_right[i]), int(tree.feature[i]),
                       float(tree.threshold[i]), int(tree.n_node_samples[i])] for i in range(tree.node_count)])
    model = {"format": "academic-isolation-forest-v1", "features": list(FEATURES), "datasetKind": kind,
             "trainedAt": datetime.now(timezone.utc).isoformat(), "sampleSize": int(estimator.max_samples_),
             "offset": float(estimator.offset_), "trees": trees}
    return model, estimator


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv"); parser.add_argument("output")
    parser.add_argument("--dataset-kind", choices=["synthetic", "institutional"], required=True)
    args = parser.parse_args()
    source = Path(args.csv)
    if source.stat().st_size > 20 * 1024 * 1024:
        raise ValueError("Dataset too large")
    with source.open(newline="", encoding="utf-8") as stream:
        reader = csv.DictReader(stream)
        if reader.fieldnames != list(FEATURES):
            raise ValueError("CSV must contain exactly the four feature names in their declared order")
        rows = list(reader)
    model, _ = train(rows, args.dataset_kind)
    raw = json.dumps(model, separators=(",", ":"), allow_nan=False).encode()
    with Path(args.output).open("xb") as stream:
        stream.write(raw)
    print("Model SHA-256:", hashlib.sha256(raw).hexdigest())
    print("Not approved for operational use. Synthetic data never establish real detection accuracy.")
