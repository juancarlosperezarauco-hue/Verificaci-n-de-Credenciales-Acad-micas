"""Summarize CodeQL SARIF without source snippets; fail closed on incomplete reports."""
import json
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
        rules={rule["id"]:rule for rule in run["tool"]["driver"].get("rules",[])}
        if "results" not in run:
            raise SystemExit("Missing static analysis results")
        for result in run["results"]:
            rule=rules.get(result.get("ruleId"),{})
            score=float(rule.get("properties",{}).get("security-severity",0))
            location=next(iter(result.get("locations",[])),{}).get("physicalLocation",{})
            findings.append({"rule":result.get("ruleId"),"securitySeverity":score,
                "path":location.get("artifactLocation",{}).get("uri"),"line":location.get("region",{}).get("startLine")})
summary={"reports":len(files),"findings":findings,"critical":sum(item["securitySeverity"]>=9 for item in findings)}
print(json.dumps(summary))
raise SystemExit(1 if summary["critical"] else 0)
