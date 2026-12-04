"""The optional provider key belongs only to the private AI runtime."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]


class GeminiConfigurationTests(unittest.TestCase):
    def test_private_overlay_keeps_the_key_out_of_frontend_backend_builds_and_ports(self):
        docker = shutil.which('docker')
        if not docker:
            self.skipTest('Docker Compose CLI required')
        env = os.environ.copy()
        env.update({key: 'fixture-only-' + key for key in ('POSTGRES_PASSWORD', 'MINIO_ROOT_USER', 'MINIO_ROOT_PASSWORD', 'JWT_SECRET', 'AI_SERVICE_TOKEN', 'MFA_ENCRYPTION_KEY', 'MAIL_ENCRYPTION_KEY', 'EVIDENCE_ENCRYPTION_KEY', 'SIGNING_ENCRYPTION_KEY')})
        env['GEMINI_API_KEY'] = 'fictitious-provider-key-for-configuration-test'
        with tempfile.TemporaryDirectory() as folder:
            empty = Path(folder)/'empty.env'; empty.write_text('')
            command = [docker, 'compose', '--env-file', str(empty), '-f', str(ROOT/'compose.aws-private.yml'), '-f', str(ROOT/'compose.gemini.yml'), 'config', '--format', 'json']
            result = subprocess.run(command, env=env, capture_output=True, text=True)
            self.assertEqual(0, result.returncode)
            services = json.loads(result.stdout)['services']
            self.assertEqual(env['GEMINI_API_KEY'], services['ai-service']['environment']['GEMINI_API_KEY'])
            self.assertFalse(services['ai-service'].get('ports'))
            for name, service in services.items():
                if name != 'ai-service': self.assertNotIn('GEMINI_API_KEY', service.get('environment', {}))
                self.assertNotIn(env['GEMINI_API_KEY'], json.dumps(service.get('build', {})))
            env.pop('GEMINI_API_KEY')
            self.assertNotEqual(0, subprocess.run(command, env=env, capture_output=True).returncode)

    @unittest.skipUnless(os.name == 'posix', 'POSIX file permissions required')
    def test_helper_rejects_executable_content_and_unprotected_or_symlinked_files(self):
        with tempfile.TemporaryDirectory() as folder:
            file = Path(folder)/'provider.env'
            helper = ROOT/'deploy/aws/gemini-options.sh'
            command = ['bash','-c','source "$1"; configure_gemini_options "$2" && printf "%s\\n" "${GEMINI_OPTIONS[@]}"','gemini-test',str(helper),str(file)]
            self.assertEqual(0, subprocess.run(command, capture_output=True).returncode)
            file.write_text('GEMINI_API_KEY=$(touch SHOULD_NOT_RUN)\n'); file.chmod(0o644)
            self.assertNotEqual(0, subprocess.run(command, capture_output=True).returncode)
            file.chmod(0o600)
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(0,result.returncode);self.assertIn('compose.gemini.yml',result.stdout)
            self.assertFalse(Path('SHOULD_NOT_RUN').exists())
            link=Path(folder)/'link.env'; link.symlink_to(file)
            command[-1]=str(link)
            self.assertNotEqual(0,subprocess.run(command,capture_output=True).returncode)
