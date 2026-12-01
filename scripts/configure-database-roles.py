"""Separate PostgreSQL runtime/migration roles after a verified backup.

Passwords are generated on the host and sent only on stdin to psql. Never put
credentials in command arguments, command output or repository files. The caller
must recreate the backend with compose.database-roles.yml after this operation.
"""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import subprocess

ROOT = Path(__file__).resolve().parents[1]
ROLE_KEYS = ('DB_RUNTIME_USERNAME', 'DB_RUNTIME_PASSWORD',
             'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')


def run_sql(args, sql):
    result = subprocess.run(
        ['docker', 'exec', '-i', args.container, 'psql', '-X', '-qAt',
         '-U', args.admin, '-d', args.database, '-v', 'ON_ERROR_STOP=1'],
        input=sql, text=True, capture_output=True, timeout=90)
    if result.returncode:
        # PostgreSQL can include the offending SQL (and credentials) in errors.
        raise RuntimeError('PostgreSQL rechazó la transición; revisa el inventario sin imprimir secretos.')
    return result.stdout.strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--container', required=True)
    parser.add_argument('--database', required=True)
    parser.add_argument('--admin', required=True)
    parser.add_argument('--env-file', type=Path, required=True)
    parser.add_argument('--backup-verified', action='store_true', required=True)
    args = parser.parse_args()
    for value in (args.container, args.database, args.admin):
        if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_.-]{0,100}', value):
            raise ValueError('Identificador operativo no válido.')
    path = args.env_file.absolute()
    if path.is_symlink() or path.parent.is_symlink() or not path.parent.is_dir():
        raise ValueError('El archivo privado debe estar en un directorio real existente.')
    values = None
    if path.exists():
        if os.name != 'nt' and path.stat().st_mode & 0o077:
            raise ValueError('El archivo de claves requiere permisos 0600.')
        values = dict(line.split('=', 1) for line in path.read_text().splitlines() if line)
        if (set(values) != set(ROLE_KEYS)
                or values['DB_RUNTIME_USERNAME'] != 'credentials_app'
                or values['DB_MIGRATION_USERNAME'] != 'credentials_migrator'
                or any(not re.fullmatch(r'[0-9a-f]{64}', values[key])
                       for key in ('DB_RUNTIME_PASSWORD', 'DB_MIGRATION_PASSWORD'))):
            raise ValueError('El archivo privado no corresponde a los roles dedicados.')
    # Refuse arbitrary databases: only an initialized credential schema is eligible.
    inventory = json.loads(run_sql(args, """
      SELECT json_build_object('admin', (SELECT rolsuper FROM pg_roles WHERE rolname=current_user),
        'migrations', (SELECT count(*) FROM public.flyway_schema_history WHERE success),
        'tenants', (SELECT count(*) FROM public.tenants),
        'students', (SELECT count(*) FROM public.student_accounts),
        'credentials', (SELECT count(*) FROM public.credentials),
        'auditExtension', current_setting('pgaudit.log', true))::text;
    """))
    if not inventory['admin'] or inventory['migrations'] < 23 or inventory['auditExtension'] not in (None, '', 'none'):
        raise ValueError('Comprueba administrador, migraciones y registro SQL antes de continuar.')
    if values is None:
        values = dict(zip(ROLE_KEYS, ('credentials_app', secrets.token_hex(32),
                                    'credentials_migrator', secrets.token_hex(32))))
        # Persist before committing role credentials, so a host crash cannot lose them.
        with open(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'w') as output:
            output.write(''.join(f'{key}={values[key]}\n' for key in ROLE_KEYS))
            output.flush()
            os.fsync(output.fileno())
    sql = (ROOT / 'deploy/database/runtime-roles.sql').read_text()
    transaction = "SET log_statement='none'; SET log_min_duration_statement=-1; BEGIN;\n" + sql
    for role_key, password_key in (('DB_RUNTIME_USERNAME', 'DB_RUNTIME_PASSWORD'),
                                   ('DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')):
        transaction += f"\nALTER ROLE {values[role_key]} LOGIN PASSWORD '{values[password_key]}';"
    transaction += '\nCOMMIT;'
    run_sql(args, transaction)
    # Exercise effective privileges with SET ROLE, including inherited PUBLIC grants.
    check = json.loads(run_sql(args, """
      SET ROLE credentials_app;
      SELECT json_build_object('runtime', current_user,
        'superuser', (SELECT rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls
                     FROM pg_roles WHERE rolname=current_user),
        'createSchema', has_database_privilege(current_user,current_database(),'CREATE'),
        'temporary', has_database_privilege(current_user,current_database(),'TEMPORARY'),
        'ddl', has_schema_privilege(current_user,'public','CREATE'),
        'owner', EXISTS(SELECT FROM pg_tables WHERE schemaname='public' AND tableowner=current_user),
        'migrationWrite', has_table_privilege(current_user,'public.flyway_schema_history','INSERT'),
        'tenants', (SELECT count(*) FROM public.tenants),
        'students', (SELECT count(*) FROM public.student_accounts),
        'credentials', (SELECT count(*) FROM public.credentials))::text;
    """))
    if any(check[key] for key in ('superuser', 'createSchema', 'temporary', 'ddl', 'owner', 'migrationWrite')):
        raise RuntimeError('Falló la comprobación de privilegios efectivos.')
    if any(check[key] != inventory[key] for key in ('tenants', 'students', 'credentials')):
        raise RuntimeError('Los conteos cambiaron durante la transición. Comprueba el mantenimiento.')
    print(json.dumps({'result': 'PASS', 'migrations': inventory['migrations'],
                      'dataPreserved': True, 'privileges': check}, ensure_ascii=False))


if __name__ == '__main__':
    try:
        main()
    except (ValueError, RuntimeError, OSError, subprocess.SubprocessError) as failure:
        # Avoid tracebacks or subprocess output containing private SQL.
        raise SystemExit(str(failure) if isinstance(failure, (ValueError, RuntimeError))
                         else 'No se pudo completar la operación privada de PostgreSQL.') from None
