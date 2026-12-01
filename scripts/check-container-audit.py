"""Keep full Trivy evidence; reject unreviewed critical findings instead of masking them."""
import json
import sys
from pathlib import Path

report=json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
if report.get("SchemaVersion") != 2 or not isinstance(report.get("Results"), list) or not report["Results"]:
    raise SystemExit("Incomplete Trivy report: container audit cannot pass")
findings=[entry for result in report.get("Results",[]) for entry in result.get("Vulnerabilities",[])]
critical=[{"id":item["VulnerabilityID"],"package":item["PkgName"],"installed":item["InstalledVersion"],
           "fixed":item.get("FixedVersion")} for item in findings if item.get("Severity")=="CRITICAL"]
print(json.dumps({"critical":critical,"high":sum(item.get("Severity")=="HIGH" for item in findings)}))
raise SystemExit(1 if critical else 0)
