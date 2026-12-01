"""Restore the schema into a disposable database, then test actual role boundaries.

Never changes source business data. Dedicated cluster roles are global in PostgreSQL:
run only on a disposable test container, never on a shared or production cluster.
"""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import uuid

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--container', required=True)
    parser.add_argument('--source', required=True)
    parser.add_argument('--admin', required=True)
    parser.add_argument('--disposable-cluster', action='store_true', required=True)
    args = parser.parse_args()
    db = 'role_rehearsal_' + uuid.uuid4().hex

    def execute(command, content=None, success=True):
        result = subprocess.run(command, input=content, capture_output=True, timeout=120)
        if success and result.returncode:
            raise RuntimeError('Falló una comprobación de PostgreSQL en el ensayo aislado (' + command[4] + ').')
        if not success and result.returncode == 0:
            raise RuntimeError('El rol de ejecución obtuvo un privilegio prohibido.')
        return result

    prefix = ['docker', 'exec', '-i', args.container]

    def sql(text, success=True):
        return execute(prefix + ['psql', '-XqAt', '-U', args.admin, '-d', db,
                                 '-v', 'ON_ERROR_STOP=1'], text.encode(), success).stdout

    snapshot = execute(prefix + ['pg_dump', '-U', args.admin, '-d', args.source, '-Fc']).stdout
    if len(snapshot) < 1000:
        raise RuntimeError('El respaldo de ensayo está vacío.')
    execute(prefix + ['createdb', '-U', args.admin, db])
    try:
        execute(prefix + ['pg_restore', '-U', args.admin, '-d', db,
                          '--no-owner', '--no-acl', '--exit-on-error'], snapshot)
        with tempfile.TemporaryDirectory(prefix='credential-db-roles-') as folder:
            env = Path(folder) / 'database-roles.env'
            command = [sys.executable, str(ROOT / 'scripts/configure-database-roles.py'),
                       '--container', args.container, '--database', db,
                       '--admin', args.admin, '--env-file', str(env), '--backup-verified']
            result = execute(command)
            report = json.loads(result.stdout)
            # Rerunning must preserve passwords and remain idempotent.
            original = env.read_bytes()
            execute(command)
            if original != env.read_bytes():
                raise RuntimeError('La repetición rotó las credenciales privadas.')
            values = dict(line.split('=', 1) for line in env.read_text().splitlines())

            def authenticated_sql(role_key, password_key, statement, success=True):
                # Use a new login, not SET ROLE from a superuser session: PostgreSQL
                # checks SET ROLE against session_user, so an admin could switch back.
                connect = (f'\\connect "host=127.0.0.1 dbname={db} user={values[role_key]} '
                           f'password={values[password_key]}"\n')
                return sql(connect + statement + '\n', success)

            def runtime_sql(statement, success=True):
                return authenticated_sql('DB_RUNTIME_USERNAME', 'DB_RUNTIME_PASSWORD', statement, success)

            def migration_sql(statement):
                return authenticated_sql('DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD', statement)

            migration_sql('CREATE TABLE public.role_probe(id int primary key, value text);')
            runtime_sql("INSERT INTO role_probe VALUES(1,'fixture'); UPDATE role_probe SET value='changed' WHERE id=1; SELECT * FROM role_probe; DELETE FROM role_probe;")
            for forbidden in (
                    'CREATE TABLE public.denied_probe(id int)',
                    'CREATE SCHEMA denied_schema',
                    'CREATE TEMP TABLE denied_temp(id int)',
                    'ALTER TABLE role_probe ADD COLUMN denied int',
                    'TRUNCATE role_probe',
                    'SELECT * FROM flyway_schema_history',
                    "UPDATE flyway_schema_history SET description='tampered'",
                    'SET ROLE credentials_migrator'):
                runtime_sql(forbidden + ';', success=False)
            migration_sql('DROP TABLE public.role_probe;')
            # Test actual password authentication from the PostgreSQL container,
            # without exposing the password in docker arguments or environment.
            for role_key, password_key in (('DB_RUNTIME_USERNAME', 'DB_RUNTIME_PASSWORD'),
                                           ('DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')):
                authenticated = authenticated_sql(role_key, password_key, 'SELECT current_user;').decode().strip()
                if authenticated != values[role_key]:
                    raise RuntimeError('Falló el ingreso con el rol separado.')
            print(json.dumps({'result': 'PASS', 'snapshotRestored': True,
                              'rolesIdempotent': True, 'migratorDdl': True,
                              'runtimeFutureTableDml': True, 'deniedOperations': 8,
                              'passwordLogins': 2, 'transition': report}))
    finally:
        execute(prefix + ['dropdb', '-U', args.admin, '--if-exists', db])


if __name__ == '__main__':
    try:
        main()
    except (RuntimeError, OSError, subprocess.SubprocessError) as failure:
        raise SystemExit(str(failure) if isinstance(failure, RuntimeError)
                         else 'Falló el ensayo aislado de roles de PostgreSQL.') from None
