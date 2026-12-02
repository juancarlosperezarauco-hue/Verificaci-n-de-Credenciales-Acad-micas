"""SMTP overlay validation uses disposable values and never contacts a mail server."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]


class SmtpComposeTests(unittest.TestCase):
    def test_authenticated_overlay_requires_credentials_and_preserves_private_ports(self):
        docker = shutil.which('docker')
        if not docker:
            self.skipTest('Docker Compose CLI required')
        env = os.environ.copy()
        keys = ('POSTGRES_PASSWORD', 'MINIO_ROOT_USER', 'MINIO_ROOT_PASSWORD', 'JWT_SECRET', 'AI_SERVICE_TOKEN',
                'MFA_ENCRYPTION_KEY', 'MAIL_ENCRYPTION_KEY', 'EVIDENCE_ENCRYPTION_KEY', 'SIGNING_ENCRYPTION_KEY',
                'SMTP_HOST', 'SMTP_USERNAME', 'SMTP_PASSWORD', 'SMTP_FROM')
        env.update({key: 'fixture-only-' + key for key in keys})
        env.update(SMTP_HOST='smtp.gmail.com', SMTP_PORT='587', SMTP_FROM='person@gmail.com')
        with tempfile.TemporaryDirectory() as folder:
            empty = Path(folder) / 'empty.env'
            empty.write_text('')
            command = [docker, 'compose', '--env-file', str(empty), '-f', str(ROOT / 'compose.aws-private.yml'),
                       '-f', str(ROOT / 'compose.smtp.yml'), 'config', '--format', 'json']
            result = subprocess.run(command, env=env, capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)
            services = json.loads(result.stdout)['services']
            smtp = services['backend']['environment']
            self.assertEqual('authenticated', smtp['SMTP_DELIVERY_MODE'])
            for key in ('AUTH', 'STARTTLS_ENABLE', 'STARTTLS_REQUIRED', 'SSL_CHECKSERVERIDENTITY'):
                self.assertEqual('true', smtp['SPRING_MAIL_PROPERTIES_MAIL_SMTP_' + key])
            ports = {(name, port['host_ip'], str(port['published'])) for name, service in services.items() for port in service.get('ports', [])}
            self.assertEqual({('frontend', '127.0.0.1', '4302'), ('mailpit', '127.0.0.1', '8126')}, ports)
            for key in ('SMTP_HOST', 'SMTP_USERNAME', 'SMTP_PASSWORD', 'SMTP_FROM'):
                missing = env.copy()
                missing.pop(key)
                result = subprocess.run(command, env=missing, capture_output=True, text=True)
                self.assertNotEqual(0, result.returncode, key)
                self.assertNotIn('fixture-only-SMTP_PASSWORD', result.stderr)


@unittest.skipIf(os.name == 'nt', 'POSIX file permissions are checked in Linux CI')
class SmtpFileTests(unittest.TestCase):
    def test_optional_private_file_requires_regular_file_and_never_executes_env(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'smtp.env'
            script = 'set -euo pipefail; source "$1"; configure_smtp_options "$2"; printf "%s\\n" "${SMTP_OPTIONS[@]}"'
            def run():
                return subprocess.run(['bash', '-c', script, 'smtp-test', str(ROOT / 'deploy/aws/smtp-options.sh'), str(path)], text=True, capture_output=True)
            self.assertEqual(0, run().returncode)
            self.assertNotIn('compose.smtp.yml', run().stdout)
            path.write_text('SMTP_PASSWORD=$(echo SHOULD_NEVER_EXECUTE)\n')
            path.chmod(0o600)
            result = run()
            self.assertEqual(0, result.returncode)
            self.assertIn('compose.smtp.yml', result.stdout)
            self.assertNotIn('SHOULD_NEVER_EXECUTE', result.stdout + result.stderr)
            path.chmod(0o644)
            self.assertNotEqual(0, run().returncode)
            path.unlink()
            path.symlink_to(Path(folder) / 'missing')
            self.assertNotEqual(0, run().returncode)


if __name__ == '__main__':
    unittest.main()
