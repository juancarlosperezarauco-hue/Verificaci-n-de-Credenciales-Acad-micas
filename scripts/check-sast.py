"""Summarize CodeQL SARIF without source snippets; fail closed on incomplete reports."""
import json
import math
import sys
from pathlib import Path

files=list(Path(sys.argv[1]).glob("*.sarif"))
if not files:
    raise SystemExit("No SARIF results: static analysis is incomplete")
findings=[]
for file in files:
    report=json.loads(file.read_text(encoding="utf-8"))
    if report.get("version")!="2.1.0" or not report.get("runs"):
        raise SystemExit("Incomplete SARIF report")
    for run in report["runs"]:
        if any(invocation.get("executionSuccessful") is False for invocation in run.get("invocations",[])):
            raise SystemExit("Static analysis execution failed")
        # CodeQL stores pack rules in tool.extensions as well as tool.driver.
        components=[run["tool"]["driver"],*run["tool"].get("extensions",[])]
        rules={rule["id"]:rule for component in components for rule in component.get("rules",[])}
        if "results" not in run:
            raise SystemExit("Missing static analysis results")
        for result in run["results"]:
            identity=result.get("ruleId") or result.get("rule",{}).get("id")
            if identity not in rules:
                raise SystemExit("Unresolved SARIF rule: severity cannot be checked")
            properties=rules[identity].get("properties",{})
            rating=properties.get("security-severity")
            if rating is None and "security" in properties.get("tags",[]):
                raise SystemExit("Unrated security finding requires manual review")
            score=float(rating) if rating is not None else None
            if score is not None and (not math.isfinite(score) or not 0<=score<=10):
                raise SystemExit("Invalid SARIF security severity")
            location=next(iter(result.get("locations",[])),{}).get("physicalLocation",{})
            findings.append({"rule":identity,"securitySeverity":score,
                "path":location.get("artifactLocation",{}).get("uri"),"line":location.get("region",{}).get("startLine")})
summary={"reports":len(files),"findings":findings,"critical":sum(item["securitySeverity"] is not None and item["securitySeverity"]>=9 for item in findings)}
print(json.dumps(summary))
raise SystemExit(1 if summary["critical"] else 0)
