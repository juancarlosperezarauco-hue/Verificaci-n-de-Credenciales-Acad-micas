"""Keep full Trivy evidence; reject unreviewed critical findings instead of masking them."""
import json
import argparse
import sys
from datetime import date
from pathlib import Path

parser=argparse.ArgumentParser()
parser.add_argument('report',type=Path)
parser.add_argument('--policy',type=Path)
options=parser.parse_args()
report=json.loads(options.report.read_text(encoding="utf-8"))
if report.get("SchemaVersion") != 2 or not isinstance(report.get("Results"), list) or not report["Results"]:
    raise SystemExit("Incomplete Trivy report: container audit cannot pass")
findings=[{**entry,"auditTarget":result.get("Target")} for result in report.get("Results",[]) for entry in result.get("Vulnerabilities",[])]
critical=[{"id":item["VulnerabilityID"],"package":item["PkgName"],"installed":item["InstalledVersion"],
           "fixed":item.get("FixedVersion"),"target":item.get("auditTarget")} for item in findings if item.get("Severity")=="CRITICAL"]
high=[{"id":item["VulnerabilityID"],"package":item["PkgName"],"installed":item["InstalledVersion"],
       "fixed":item.get("FixedVersion"),"target":item.get("auditTarget")} for item in findings if item.get("Severity")=="HIGH"]
exceptions={}
if options.policy:
    for entry in json.loads(options.policy.read_text(encoding='utf-8'))['exceptions']:
        if date.fromisoformat(entry['expires'])<date.today() or not Path(entry['evidence']).is_file() or not entry.get('reason') or not entry.get('reference'):
            raise SystemExit('Expired or incomplete container advisory exception')
        if entry['ecosystem']=='Maven':
            for identity in [entry['id'],*entry.get('aliases',[])]:
                exceptions[(entry['name'],entry['version'],identity)]=entry
accepted=[];unresolved=[]
for item in critical:
    entry=exceptions.get((item['package'],item['installed'],item['id']))
    if entry:accepted.append({**item,'reason':entry['reason'],'expires':entry['expires']})
    else:unresolved.append(item)
print(json.dumps({"critical":critical,"conditionalExceptions":accepted,"unresolvedCritical":unresolved,"high":len(high),"highFindings":high}))
raise SystemExit(1 if unresolved else 0)
