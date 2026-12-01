"""Prevent normal AWS startup/demo operations from reverting dedicated DB roles."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]


@unittest.skipIf(os.name == 'nt', 'POSIX permissions are exercised on Linux in CI')
class DatabaseRoleOptionsTests(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.env = Path(self.folder.name) / 'database-roles.env'

    def tearDown(self):
        self.folder.cleanup()

    def options(self):
        script = 'set -euo pipefail; source "$1"; configure_database_role_options "$2"; printf "%s\\n" "${DATABASE_ROLE_OPTIONS[@]}"'
        return subprocess.run(['bash', '-c', script, 'database-role-test',
                               str(ROOT / 'deploy/aws/database-role-options.sh'), str(self.env)],
                              capture_output=True, text=True)

    def test_legacy_hosts_do_not_get_an_unconfigured_role_overlay(self):
        result = self.options()
        self.assertEqual(result.returncode, 0)
        self.assertNotIn('compose.database-roles.yml', result.stdout)

    def test_protected_credentials_enable_overlay_without_printing_their_contents(self):
        self.env.write_text('DB_RUNTIME_PASSWORD=private-test-value\n')
        self.env.chmod(0o600)
        result = self.options()
        self.assertEqual(result.returncode, 0)
        self.assertIn('compose.database-roles.yml', result.stdout)
        self.assertNotIn('private-test-value', result.stdout + result.stderr)

    def test_world_readable_credentials_fail_closed(self):
        self.env.write_text('private-test-value')
        self.env.chmod(0o644)
        self.assertNotEqual(self.options().returncode, 0)

    def test_symlinks_and_directories_fail_closed(self):
        other = Path(self.folder.name) / 'other'
        other.write_text('private-test-value')
        other.chmod(0o600)
        self.env.symlink_to(other)
        self.assertNotEqual(self.options().returncode, 0)
        self.env.unlink()
        self.env.mkdir(mode=0o700)
        self.assertNotEqual(self.options().returncode, 0)

    def test_all_backend_startup_paths_keep_installed_roles(self):
        for name in ('start-private.sh', 'start-university-demo.sh', 'stop-university-demo.sh'):
            text = (ROOT / 'deploy/aws' / name).read_text()
            self.assertIn('configure_database_role_options', text)
            self.assertIn('"${DATABASE_ROLE_OPTIONS[@]}"', text)
