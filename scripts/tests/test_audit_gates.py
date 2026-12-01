"""Regression checks that audit tools cannot silently turn missing severity into success."""
import copy
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from datetime import date,timedelta

ROOT=Path(__file__).resolve().parents[2]

class AuditGates(unittest.TestCase):
    def run_report(self,script,report,sarif=False):
        with tempfile.TemporaryDirectory() as directory:
            file=Path(directory)/('fixture.sarif' if sarif else 'fixture.json')
            file.write_text(json.dumps(report),encoding='utf-8')
            return subprocess.run([sys.executable,str(ROOT/'scripts'/script),directory if sarif else str(file)],capture_output=True,text=True)

    def sast(self,score='9.8',extension=False):
        rule={'id':'synthetic/security','properties':{'security-severity':score,'tags':['security']}}
        tool={'driver':{'rules':[] if extension else [rule]}}
        if extension:tool['extensions']=[{'rules':[rule]}]
        return {'version':'2.1.0','runs':[{'tool':tool,'results':[{'ruleId':rule['id']}]}]}

    def test_clean_analysis_is_accepted(self):
        report=self.sast();report['runs'][0]['results']=[]
        self.assertEqual(0,self.run_report('check-sast.py',report,True).returncode)

    def test_critical_findings_in_driver_and_extension_both_fail(self):
        for extension in (False,True):
            result=self.run_report('check-sast.py',self.sast(extension=extension),True)
            self.assertEqual(1,result.returncode)
            self.assertEqual(9.8,json.loads(result.stdout)['findings'][0]['securitySeverity'])

    def test_extension_score_is_preserved_for_review(self):
        result=self.run_report('check-sast.py',self.sast('8.8',True),True)
        self.assertEqual(0,result.returncode)
        self.assertEqual(8.8,json.loads(result.stdout)['findings'][0]['securitySeverity'])

    def test_missing_rule_or_unrated_security_finding_fails(self):
        report=self.sast();report['runs'][0]['tool']['driver']['rules']=[]
        self.assertNotEqual(0,self.run_report('check-sast.py',report,True).returncode)
        report=self.sast();del report['runs'][0]['tool']['driver']['rules'][0]['properties']['security-severity']
        self.assertNotEqual(0,self.run_report('check-sast.py',report,True).returncode)

    def test_incomplete_or_failed_analysis_is_rejected(self):
        for report in ({},{'version':'2.1.0','runs':[]}):
            self.assertNotEqual(0,self.run_report('check-sast.py',report,True).returncode)
        report=self.sast();report['runs'][0]['invocations']=[{'executionSuccessful':False}]
        self.assertNotEqual(0,self.run_report('check-sast.py',report,True).returncode)

    def test_container_clean_critical_and_incomplete(self):
        report={'SchemaVersion':2,'Results':[{'Vulnerabilities':[]}]}
        self.assertEqual(0,self.run_report('check-container-audit.py',report).returncode)
        critical=copy.deepcopy(report)
        critical['Results'][0]['Vulnerabilities']=[{'VulnerabilityID':'synthetic','PkgName':'fixture','InstalledVersion':'0','Severity':'CRITICAL'}]
        self.assertEqual(1,self.run_report('check-container-audit.py',critical).returncode)
        for incomplete in ({},{'SchemaVersion':2,'Results':[]}):
            self.assertNotEqual(0,self.run_report('check-container-audit.py',incomplete).returncode)

    def test_container_policy_only_accepts_exact_package_version_and_unexpired_alias(self):
        with tempfile.TemporaryDirectory() as directory:
            folder=Path(directory);report=folder/'report.json';policy=folder/'policy.json'
            item={'VulnerabilityID':'CVE-synthetic','PkgName':'fixture:library','InstalledVersion':'1','Severity':'CRITICAL'}
            entry={'ecosystem':'Maven','name':'fixture:library','version':'1','id':'GHSA-synthetic','aliases':['CVE-synthetic'],
                'expires':str(date.today()+timedelta(days=1)),'evidence':str(Path(__file__).resolve()),'reason':'Synthetic fixture only','reference':'https://example.test'}
            def run():
                report.write_text(json.dumps({'SchemaVersion':2,'Results':[{'Vulnerabilities':[item]}]}))
                policy.write_text(json.dumps({'exceptions':[entry]}))
                return subprocess.run([sys.executable,str(ROOT/'scripts/check-container-audit.py'),str(report),'--policy',str(policy)],capture_output=True)
            self.assertEqual(0,run().returncode)
            item['InstalledVersion']='2';self.assertNotEqual(0,run().returncode)
            item['InstalledVersion']='1';item['PkgName']='other:library';self.assertNotEqual(0,run().returncode)
            item['PkgName']='fixture:library';entry['expires']=str(date.today()-timedelta(days=1));self.assertNotEqual(0,run().returncode)

if __name__=='__main__':unittest.main()
