"""Probe checks use a fake SMTP peer and never send email or contact Google."""
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import smtplib
import ssl
import tempfile
import unittest
from unittest.mock import Mock

spec = importlib.util.spec_from_file_location('gmail_probe', Path(__file__).resolve().parents[1] / 'verify-gmail.py')
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


class GmailProbeTests(unittest.TestCase):
    def configuration(self):
        return {'SMTP_HOST': 'smtp.gmail.com', 'SMTP_PORT': '587', 'SMTP_USERNAME': 'fixture@gmail.com',
                'SMTP_FROM': 'fixture@gmail.com', 'SMTP_PASSWORD': 'private-test-password'}

    def file(self, folder, **changes):
        values = self.configuration()
        values.update(changes)
        filename = Path(folder) / 'gmail.env'
        filename.write_text('\n'.join(key+'='+value for key, value in values.items()), encoding='utf-8')
        filename.chmod(0o600)
        return filename

    def test_probe_requires_verified_tls_before_authentication_and_never_sends_mail(self):
        client = Mock()
        peer = Mock()
        peer.__enter__ = Mock(return_value=client)
        peer.__exit__ = Mock(return_value=False)
        factory = Mock(return_value=peer)
        report = probe.verify(self.configuration(), factory)
        factory.assert_called_once_with('smtp.gmail.com', 587, timeout=8)
        context = client.starttls.call_args.kwargs['context']
        self.assertTrue(context.check_hostname)
        self.assertEqual(ssl.CERT_REQUIRED, context.verify_mode)
        self.assertGreaterEqual(context.minimum_version, ssl.TLSVersion.TLSv1_2)
        self.assertEqual(['ehlo', 'starttls', 'ehlo', 'login'], [call[0] for call in client.method_calls])
        self.assertEqual('AUTHENTICATED', report['code'])
        self.assertFalse(report['messageSent'])
        self.assertFalse(report['deliveryVerified'])
        self.assertNotIn('private-test-password', json.dumps(report))

    def test_failure_messages_cannot_disclose_provider_response_or_secret(self):
        for error, code in [(smtplib.SMTPAuthenticationError(535, b'private-test-password'), 'AUTHENTICATION_REJECTED'),
                            (ssl.SSLCertVerificationError('private-test-password'), 'TLS_UNAVAILABLE'),
                            (TimeoutError('private-test-password'), 'NETWORK_UNAVAILABLE')]:
            report = probe.verify(self.configuration(), Mock(side_effect=error))
            self.assertEqual(code, report['code'])
            self.assertFalse(report['authenticated'])
            self.assertNotIn('private-test-password', json.dumps(report))

    def test_explicit_delivery_test_is_only_to_the_owner_and_does_not_claim_inbox_receipt(self):
        client = Mock()
        client.send_message.return_value = {}
        peer = Mock()
        peer.__enter__ = Mock(return_value=client)
        peer.__exit__ = Mock(return_value=False)
        report = probe.verify(self.configuration(), Mock(return_value=peer), send_test=True)
        self.assertEqual('TEST_ACCEPTED', report['code'])
        self.assertTrue(report['messageSent'])
        self.assertFalse(report['deliveryVerified'])
        message = client.send_message.call_args.args[0]
        self.assertEqual('fixture@gmail.com', message['To'])
        self.assertEqual('fixture@gmail.com', message['From'])
        self.assertEqual(['fixture@gmail.com'], client.send_message.call_args.kwargs['to_addrs'])
        self.assertIn(report['reference'], message.get_content())
        self.assertNotIn('private-test-password', message.as_string())
        self.assertEqual(['ehlo', 'starttls', 'ehlo', 'login', 'send_message'], [call[0] for call in client.method_calls])

    def test_refused_test_is_not_reported_as_sent(self):
        client = Mock()
        client.send_message.return_value = {'fixture@gmail.com': (550, b'private-test-password')}
        peer = Mock()
        peer.__enter__ = Mock(return_value=client)
        peer.__exit__ = Mock(return_value=False)
        report = probe.verify(self.configuration(), Mock(return_value=peer), send_test=True)
        self.assertEqual('TEST_REJECTED', report['code'])
        self.assertFalse(report['messageSent'])
        self.assertNotIn('private-test-password', json.dumps(report))

    def test_only_an_external_regular_private_configuration_is_read(self):
        with tempfile.TemporaryDirectory() as folder:
            filename = self.file(folder)
            self.assertEqual(self.configuration(), probe.read_configuration(filename))
            for values in [{'SMTP_PASSWORD': ''}, {'SMTP_HOST': 'mailpit'}, {'SMTP_FROM': 'other@gmail.com'}, {'SMTP_PORT': '25'}]:
                self.file(folder, **values)
                with self.assertRaises(ValueError):
                    probe.read_configuration(filename)
            self.file(folder)
            filename.write_text(filename.read_text()+'\nSMTP_PASSWORD=duplicate', encoding='utf-8')
            with self.assertRaises(ValueError):
                probe.read_configuration(filename)

    @unittest.skipIf(os.name == 'nt', 'POSIX permissions')
    def test_readable_by_others_or_symlink_configurations_are_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            filename = self.file(folder)
            filename.chmod(0o644)
            with self.assertRaises(ValueError):
                probe.read_configuration(filename)
            link = Path(folder) / 'link.env'
            link.symlink_to(filename)
            with self.assertRaises(ValueError):
                probe.read_configuration(link)

    def test_empty_configuration_never_connects_or_echoes_the_private_file(self):
        with tempfile.TemporaryDirectory() as folder:
            filename = self.file(folder, SMTP_PASSWORD='')
            output = io.StringIO()
            with contextlib.redirect_stdout(output):
                self.assertEqual(1, probe.main(['--env-file', str(filename)]))
            report = json.loads(output.getvalue())
            self.assertEqual('PRIVATE_CONFIGURATION_REQUIRED', report['code'])
            self.assertNotIn(str(filename), output.getvalue())
            self.assertNotIn('fixture@gmail.com', output.getvalue())


if __name__ == '__main__':
    unittest.main()
