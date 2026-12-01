"""Bounded Git blob scan. Reports fingerprints and paths, never matching secret values."""
import argparse
import hashlib
import json
import re
import subprocess
from pathlib import Path

PATTERNS = {
    "private-key-material": rb"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----\s+[A-Za-z0-9+/=\r\n]{128,}-----END (?:RSA |EC |OPENSSH )?PRIVATE KEY-----",
    "github-token": rb"\bgh[pousr]_[A-Za-z0-9]{30,}\b|\bgithub_pat_[A-Za-z0-9_]{50,}\b",
    "aws-access-key-id": rb"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b",
    "google-api-key-review": rb"\bAIza[A-Za-z0-9_-]{35}\b",
}


def scan(history=True):
    command = ["git", "rev-list", "--objects", "--all"] if history else ["git", "ls-tree", "-r", "HEAD"]
    entries = subprocess.check_output(command).decode("utf-8", errors="replace").splitlines()
    records = {}
    for entry in entries:
        if history:
            oid, _, path = entry.partition(" ")
        else:
            metadata, _, path = entry.partition("\t")
            oid = metadata.split()[-1]
        records.setdefault(oid, path)
    hits, scanned, skipped = [], 0, 0
    process = subprocess.Popen(["git", "cat-file", "--batch"], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    try:
        for oid, path in records.items():
            process.stdin.write((oid + "\n").encode()); process.stdin.flush()
            header = process.stdout.readline().split()
            if len(header) != 3:
                raise RuntimeError("Unable to inspect Git objects")
            kind, size = header[1], int(header[2])
            if kind!=b"blob" or size>1024*1024:
                remaining=size
                while remaining:
                    chunk=process.stdout.read(min(remaining,65536))
                    if not chunk:raise RuntimeError("Incomplete Git object")
                    remaining-=len(chunk)
                process.stdout.read(1)
                if kind==b"blob":skipped+=1
                continue
            content = process.stdout.read(size)
            process.stdout.read(1)
            scanned += 1
            for name, pattern in PATTERNS.items():
                for match in re.finditer(pattern, content):
                    hits.append({"path": path, "blob": oid, "pattern": name,
                                 "line": content[:match.start()].count(b"\n") + 1,
                                 "fingerprint": hashlib.sha256(match.group()).hexdigest()[:16]})
    finally:
        process.stdin.close(); process.stdout.close(); process.wait()
    return {"history": history, "blobsScanned": scanned, "oversizedBlobsSkipped": skipped,
            "patterns": list(PATTERNS), "findings": hits,
            "limitation": "Pattern scan, not a guarantee that no generic credential exists. Findings require human classification."}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--head-only", action="store_true")
    args = parser.parse_args()
    result = scan(not args.head_only)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2), encoding="utf-8")
    print(json.dumps(result))
    raise SystemExit(1 if result["findings"] else 0)
