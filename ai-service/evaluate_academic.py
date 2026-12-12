"""Evaluate an offline model on labelled holdout features, without approving it.

reviewRequired (0/1) means an independently reviewed inconsistency, not proven fraud.
Provenance and holdout independence require human review. No activation or retraining.
"""
import argparse
import csv
import hashlib
import io
import json
from datetime import datetime, timezone
from pathlib import Path

from app.academic import FEATURES, Features, decision, load_model


def evaluate(model_file, expected_digest, validation_file, dataset_kind):
    if dataset_kind not in {"synthetic", "institutional"}:
        raise ValueError("Declare the validation data provenance")
    model = load_model(str(model_file), expected_digest)
    with Path(validation_file).open("rb") as stream:
        raw = stream.read(20 * 1024 * 1024 + 1)
    if len(raw) > 20 * 1024 * 1024:
        raise ValueError("Validation dataset exceeds 20 MiB")
    reader = csv.DictReader(io.StringIO(raw.decode("utf-8"), newline=""))
    if reader.fieldnames != [*FEATURES, "reviewRequired"]:
        raise ValueError("Use exactly the four features and reviewRequired, without personal data")
    counts = {"truePositive": 0, "falsePositive": 0, "trueNegative": 0, "falseNegative": 0}
    rows = 0
    for row in reader:
        rows += 1
        if rows > 100_000:
            raise ValueError("At most 100000 validation rows are permitted")
        if None in row or row.get("reviewRequired") not in {"0", "1"}:
            raise ValueError("Each row needs the declared columns and a 0/1 label")
        features = Features.model_validate({key: row[key] for key in FEATURES})
        predicted = decision(model, [getattr(features, key) for key in FEATURES]) < 0
        labelled = row["reviewRequired"] == "1"
        counts[("true" if predicted == labelled else "false") + ("Positive" if predicted else "Negative")] += 1
    tp, fp, tn, fn = (counts[key] for key in ["truePositive", "falsePositive", "trueNegative", "falseNegative"])
    if rows < 20 or not (tp + fn) or not (tn + fp):
        raise ValueError("Use at least 20 holdout rows labelled with both classes")
    def ratio(numerator, denominator):
        return numerator / denominator if denominator else None
    synthetic = dataset_kind == "synthetic" or model["datasetKind"] == "synthetic"
    return {
        "kind": "academic-model-holdout-evaluation", "schemaVersion": 1,
        "evaluatedAt": datetime.now(timezone.utc).isoformat(),
        "modelSha256": expected_digest, "datasetSha256": hashlib.sha256(raw).hexdigest(),
        "modelDatasetKind": model["datasetKind"], "validationDatasetKind": dataset_kind,
        "rows": rows, "label": "reviewRequired", "decisionThreshold": 0,
        "confusionMatrix": counts,
        "metrics": {"precision": ratio(tp, tp + fp), "recall": ratio(tp, tp + fn),
                    "specificity": ratio(tn, tn + fp), "falsePositiveRate": ratio(fp, fp + tn),
                    "f1": ratio(2 * tp, 2 * tp + fp + fn)},
        "evidenceScope": "SYNTHETIC_ONLY" if synthetic else "HOLDOUT_METRICS_ONLY",
        "independentHoldoutConfirmed": False, "institutionalApproval": "NOT_RECORDED",
        "operationalActivation": False,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model"); parser.add_argument("validation_csv"); parser.add_argument("report")
    parser.add_argument("--model-sha256", required=True)
    parser.add_argument("--dataset-kind", choices=["synthetic", "institutional"], required=True)
    args = parser.parse_args()
    if Path(args.report).resolve() in {Path(args.model).resolve(), Path(args.validation_csv).resolve()}:
        parser.error("The output must differ from the model and dataset")
    try:
        report = evaluate(args.model, args.model_sha256, args.validation_csv, args.dataset_kind)
        with Path(args.report).open("x", encoding="utf-8") as stream:
            json.dump(report, stream, indent=2, allow_nan=False); stream.write("\n")
    except Exception:
        # Never print invalid input rows, which could contain unintended personal data.
        parser.exit(1, "Evaluation failed. Check digest, numeric schema, 0/1 labels, both classes, limits and a new output path. Input data are not printed.\n")
    print("Holdout report written. This command does not approve or activate the model.")


if __name__ == "__main__":
    main()
