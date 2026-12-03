import importlib.util
import json
from pathlib import Path
from unittest import TestCase, mock

spec = importlib.util.spec_from_file_location('audit_rate_reset', Path(__file__).resolve().parents[1] / 'reset-audit-rate-limits.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class AuditRateResetTests(TestCase):
    def container(self, project='credentials-v3-audit'):
        return json.dumps([{'Name': '/' + module.CONTAINER, 'State': {'Running': True},
                            'Config': {'Labels': {'com.docker.compose.project': project,
                                                 'com.docker.compose.service': 'postgres'}}}])

    @mock.patch.dict(module.os.environ, {}, clear=True)
    def test_missing_scope_cannot_even_inspect_docker(self):
        with mock.patch.object(module, 'run') as run:
            with self.assertRaises(ValueError): module.reset()
            run.assert_not_called()

    @mock.patch.dict(module.os.environ, {'E2E_ALLOW_FIXTURES': 'isolated-audit'})
    def test_other_project_cannot_connect_or_delete(self):
        with mock.patch.object(module, 'run', return_value=self.container('credenciales-aws-private')) as run:
            with self.assertRaises(ValueError): module.reset()
            self.assertEqual(run.call_count, 1)

    @mock.patch.dict(module.os.environ, {'E2E_ALLOW_FIXTURES': 'isolated-audit'})
    def test_wrong_database_stops_before_any_mutation(self):
        with mock.patch.object(module, 'run', side_effect=[self.container(), 'audit', 'credentials']) as run:
            with self.assertRaises(ValueError): module.reset()
            self.assertFalse(any('delete' in str(call).lower() for call in run.call_args_list))

    @mock.patch.dict(module.os.environ, {'E2E_ALLOW_FIXTURES': 'isolated-audit'})
    def test_resets_only_attempt_counters_and_compares_business_counts(self):
        with mock.patch.object(module, 'run', side_effect=[self.container(), 'audit', module.DATABASE, '4|8|12', '42', '4|8|12']) as run:
            report = module.reset()
            self.assertTrue(report['businessRowCountsUnchanged'])
            self.assertEqual(report['rateCountersRemoved'], 42)
            mutations = [call.args[1] for call in run.call_args_list if len(call.args)>1 and 'delete' in call.args[1]]
            self.assertEqual(mutations, ['with removed as (delete from auth_rate_limits returning 1) select count(*) from removed;\n'])
