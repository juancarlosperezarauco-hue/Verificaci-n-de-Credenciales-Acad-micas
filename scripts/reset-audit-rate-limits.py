"""Reset only rate-limit fixtures between independent scenarios in the isolated audit stack."""
import argparse
import json
import os
import re
import subprocess

CONTAINER = 'credentials-v3-audit-postgres-1'
DATABASE = 'credentials_audit'


def run(command, content=None):
    result = subprocess.run(command, input=content, text=True, capture_output=True, timeout=30)
    if result.returncode:
        raise RuntimeError('No se pudo comprobar el entorno audit aislado; no se continúa.')
    return result.stdout.strip()


def reset():
    if os.environ.get('E2E_ALLOW_FIXTURES') != 'isolated-audit':
        raise ValueError('Solo se permite el entorno de fixtures audit aislado.')
    container = json.loads(run(['docker', 'inspect', CONTAINER]))[0]
    labels = container.get('Config', {}).get('Labels', {})
    if (container.get('Name') != '/' + CONTAINER
            or labels.get('com.docker.compose.project') != 'credentials-v3-audit'
            or labels.get('com.docker.compose.service') != 'postgres'
            or not container.get('State', {}).get('Running')):
        raise ValueError('El contenedor no pertenece al proyecto audit aislado.')
    user = run(['docker', 'exec', CONTAINER, 'printenv', 'POSTGRES_USER'])
    if not re.fullmatch(r'[a-zA-Z_][a-zA-Z_0-9]{0,62}', user):
        raise ValueError('Usuario de ensayo no válido.')
    command = ['docker', 'exec', '-i', CONTAINER, 'psql', '-XqAt', '-U', user,
               '-d', DATABASE, '-v', 'ON_ERROR_STOP=1']
    if run(command, 'select current_database();\n') != DATABASE:
        raise ValueError('La base no corresponde al ensayo aislado.')
    counts = 'select (select count(*) from tenants),(select count(*) from student_accounts),(select count(*) from credentials);\n'
    before = run(command, counts)
    removed = run(command, 'with removed as (delete from auth_rate_limits returning 1) select count(*) from removed;\n')
    if not removed.isdigit() or run(command, counts) != before:
        raise RuntimeError('Los datos del ensayo requieren revisión.')
    return {'scope': 'credentials-v3-audit', 'rateCountersRemoved': int(removed),
            'businessRowCountsUnchanged': True}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--isolated-ci', required=True, action='store_true')
    parser.parse_args()
    print(json.dumps(reset()))
