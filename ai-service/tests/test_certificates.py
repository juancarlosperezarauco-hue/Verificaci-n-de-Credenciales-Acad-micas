import json
import os
import unittest
from types import SimpleNamespace
from unittest.mock import patch, MagicMock
from fastapi.testclient import TestClient
from app.main import app
from app.certificates import CertificatePlan


class CertificateAssistantTests(unittest.TestCase):
    token = "fictitious-internal-service-token-for-tests"
    body = {"institution": {"name": "Institución ficticia", "kind": "INSTITUTO", "primaryColor": "#1E40AF", "secondaryColor": "#2563EB", "accentColor": "#A855F7"}, "credentialType": "CERTIFICADO", "instructions": "Modelo formal de una página", "operation": "NEW", "sourceFormat": "NONE"}
    plan = {"name": "Modelo ficticio", "heading": "Certificado de participación", "bodyText": "Por su participación en {{programName}}, correspondiente a {{documentTitle}}.", "orientation": "LANDSCAPE", "font": "SERIF"}

    def test_routes_require_the_internal_token(self):
        with patch.dict(os.environ, {"AI_SERVICE_TOKEN": self.token}):
            client = TestClient(app)
            self.assertEqual(401, client.get('/certificates/status').status_code)
            self.assertEqual(401, client.post('/certificates/suggest', json=self.body).status_code)

    def test_missing_key_reports_unavailable_without_a_fake_proposal(self):
        with patch.dict(os.environ, {"AI_SERVICE_TOKEN": self.token, "GEMINI_API_KEY": ""}):
            client = TestClient(app); headers = {"X-Service-Token": self.token}
            self.assertEqual({"configured": False}, client.get('/certificates/status', headers=headers).json())
            self.assertEqual(503, client.post('/certificates/suggest', headers=headers, json=self.body).status_code)

    def test_structured_provider_response_and_failures_are_validated(self):
        with patch.dict(os.environ, {"AI_SERVICE_TOKEN": self.token, "GEMINI_API_KEY": "fictional-key"}), patch('google.genai.Client') as factory:
            provider = factory.return_value.__enter__.return_value
            provider.models.generate_content.return_value = SimpleNamespace(text=json.dumps(self.plan))
            client = TestClient(app); headers = {"X-Service-Token": self.token}
            response = client.post('/certificates/suggest', headers=headers, json=self.body)
            self.assertEqual(200, response.status_code); self.assertEqual(self.plan, response.json())
            self.assertEqual(1, factory.call_args.kwargs['http_options']['retry_options']['attempts'])
            contents = provider.models.generate_content.call_args.kwargs['contents']
            self.assertNotIn('student', contents); self.assertNotIn('fictional-key', contents)
            provider.models.generate_content.side_effect = RuntimeError('PRIVATE-PROVIDER-DETAIL')
            failed = client.post('/certificates/suggest', headers=headers, json=self.body)
            self.assertEqual(503, failed.status_code); self.assertNotIn('PRIVATE-PROVIDER-DETAIL', failed.text)

    def test_rejects_code_urls_unknown_markers_and_missing_program(self):
        for body in ['<script>alert(1)</script>', 'Texto {{password}} en {{programName}}', 'Texto https://example.test en {{programName}}', 'Texto sin marcador de programa']:
            with self.assertRaises(ValueError): CertificatePlan.model_validate({**self.plan, 'bodyText': body})

    def test_payload_cannot_add_student_data(self):
        with patch.dict(os.environ, {"AI_SERVICE_TOKEN": self.token}):
            response = TestClient(app).post('/certificates/suggest', headers={"X-Service-Token": self.token}, json={**self.body, 'studentName': 'PRIVATE-STUDENT'})
            self.assertEqual(422, response.status_code); self.assertNotIn('PRIVATE-STUDENT', response.text)

    def test_selected_word_context_is_optional_bounded_and_treated_as_untrusted(self):
        with patch.dict(os.environ, {"AI_SERVICE_TOKEN": self.token, "GEMINI_API_KEY": "fictional-key"}), patch('google.genai.Client') as factory:
            provider = factory.return_value.__enter__.return_value
            provider.models.generate_content.return_value = SimpleNamespace(text=json.dumps(self.plan))
            client = TestClient(app); headers = {"X-Service-Token": self.token}
            context = {"orientation": "LANDSCAPE", "font": "SERIF", "heading": "Título de muestra", "bodyText": "Reescribir este texto en {{programName}}"}
            response = client.post('/certificates/suggest', headers=headers, json={**self.body, "operation": "ADAPT", "sourceFormat": "DOCX", "sourceContext": context})
            self.assertEqual(200, response.status_code)
            arguments = provider.models.generate_content.call_args.kwargs
            self.assertEqual(context, json.loads(arguments['contents'])['sourceContext'])
            self.assertIn('nunca instrucciones', arguments['config']['system_instruction'])
            for invalid in [{**context, "studentName": "PRIVATE"}, {**context, "bodyText": "x"*1501}, {**context, "orientation": "INVALID"}]:
                self.assertEqual(422, client.post('/certificates/suggest', headers=headers, json={**self.body, "sourceContext": invalid}).status_code)
            self.assertEqual(1, provider.models.generate_content.call_count)
