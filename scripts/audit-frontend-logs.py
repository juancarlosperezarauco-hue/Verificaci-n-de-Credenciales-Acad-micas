"""Verify access-log redaction using a random canary in the fixed isolated stack."""
import json
import os
import secrets
import subprocess
import urllib.request

if os.environ.get('E2E_ALLOW_FIXTURES')!='isolated-audit':
    raise SystemExit('Log privacy probe only runs in the isolated audit environment')
canary=secrets.token_hex(16)
request=urllib.request.Request('http://127.0.0.1:4301/verify?token='+canary,
    headers={'Authorization':'Bearer '+canary,'Cookie':'audit='+canary})
with urllib.request.urlopen(request,timeout=10) as response:
    if response.status!=200:raise SystemExit('Frontend probe did not succeed')
logs=subprocess.check_output(['docker','compose','-p','credentials-v3-audit','-f','compose.audit.yml',
    '--env-file','.local-backups/ci.env','logs','--no-log-prefix','--tail','100','frontend'],text=True)
if canary in logs:raise SystemExit('Private canary appeared in frontend logs')
records=[]
for line in logs.splitlines():
    try:records.append(json.loads(line))
    except ValueError:pass
if not any(isinstance(row,dict) and row.get('method')=='GET' and row.get('status')==200 for row in records):
    raise SystemExit('Structured frontend access evidence is missing')
print('Frontend access logs omit query, cookies and bearer; structured response evidence verified.')
