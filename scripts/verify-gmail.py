"""Check Gmail SMTP from a private file; sends only an explicitly requested owner test."""
import argparse
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import smtplib
import ssl
import stat
from email.message import EmailMessage
from email.utils import formatdate, make_msgid
import uuid

ROOT = Path(__file__).resolve().parents[1]
KEYS = {'SMTP_HOST', 'SMTP_PORT', 'SMTP_USERNAME', 'SMTP_PASSWORD', 'SMTP_FROM'}


def read_configuration(filename):
    original = Path(filename)
    if original.is_symlink():
        raise ValueError('PRIVATE_CONFIGURATION_REQUIRED')
    path = original.resolve(strict=True)
    info = path.stat()
    if not stat.S_ISREG(info.st_mode) or info.st_size > 16384 or path.is_relative_to(ROOT):
        raise ValueError('PRIVATE_CONFIGURATION_REQUIRED')
    if os.name != 'nt' and (stat.S_IMODE(info.st_mode) != 0o600 or info.st_uid != os.geteuid()):
        raise ValueError('PRIVATE_CONFIGURATION_REQUIRED')
    values = {}
    for line in path.read_text(encoding='utf-8-sig').splitlines():
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        key, separator, value = line.partition('=')
        key, value = key.strip(), value.strip()
        if not separator or key not in KEYS or key in values:
            raise ValueError('INVALID_CONFIGURATION')
        if len(value) >= 2 and value[0] == value[-1] and value[0] in ('"', "'"):
            value = value[1:-1]
        if any(ord(char) < 32 for char in value):
            raise ValueError('INVALID_CONFIGURATION')
        values[key] = value
    if set(values) != KEYS or not all(values.values()):
        raise ValueError('CONFIGURATION_REQUIRED')
    if values['SMTP_HOST'].lower() != 'smtp.gmail.com' or values['SMTP_PORT'] != '587':
        raise ValueError('INVALID_CONFIGURATION')
    if not re.fullmatch(r'[A-Za-z0-9._%+-]+@gmail\.com', values['SMTP_USERNAME'], re.I):
        raise ValueError('INVALID_CONFIGURATION')
    if values['SMTP_FROM'].lower() != values['SMTP_USERNAME'].lower():
        raise ValueError('INVALID_CONFIGURATION')
    values['SMTP_PASSWORD'] = values['SMTP_PASSWORD'].replace(' ', '')
    if not values['SMTP_PASSWORD'] or len(values['SMTP_PASSWORD']) > 256:
        raise ValueError('CONFIGURATION_REQUIRED')
    return values


def verify(configuration, factory=smtplib.SMTP, *, send_test=False):
    report = {'kind': 'gmail-smtp-connection', 'checkedAt': datetime.now(timezone.utc).isoformat(),
              'tcpConnected': False, 'tlsVerified': False, 'authenticated': False,
              'messageSent': False, 'deliveryVerified': False, 'code': 'NOT_CHECKED'}
    context = ssl.create_default_context()
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    try:
        with factory('smtp.gmail.com', 587, timeout=8) as client:
            report['tcpConnected'] = True
            client.ehlo()
            client.starttls(context=context)
            report['tlsVerified'] = True
            client.ehlo()
            client.login(configuration['SMTP_USERNAME'], configuration['SMTP_PASSWORD'])
            report['authenticated'] = True
            report['code'] = 'AUTHENTICATED'
            if send_test:
                reference = 'PILOTO-' + uuid.uuid4().hex[:12].upper()
                message = EmailMessage()
                message['From'] = configuration['SMTP_FROM']
                message['To'] = configuration['SMTP_FROM']
                message['Subject'] = 'Prueba de correo de Credenciales Académicas · ' + reference
                message['Date'] = formatdate(localtime=False)
                message['Message-ID'] = make_msgid(domain='gmail.com')
                message.set_content('Prueba solicitada por el titular para validar el correo de la plataforma.\n'
                                    'Referencia: ' + reference + '\n'
                                    'La aceptación SMTP no confirma la recepción. Comprueba la bandeja de entrada y spam.\n'
                                    'Este mensaje no contiene contraseñas, códigos de acceso ni documentos.\n')
                refused = client.send_message(message, from_addr=configuration['SMTP_FROM'],
                                              to_addrs=[configuration['SMTP_FROM']])
                report['messageSent'] = not bool(refused)
                report['reference'] = reference
                report['code'] = 'TEST_ACCEPTED' if report['messageSent'] else 'TEST_REJECTED'
    except smtplib.SMTPAuthenticationError:
        report['code'] = 'AUTHENTICATION_REJECTED'
    except (ssl.SSLError, smtplib.SMTPNotSupportedError):
        report['code'] = 'TLS_UNAVAILABLE'
    except (OSError, TimeoutError):
        report['code'] = 'NETWORK_UNAVAILABLE'
    except smtplib.SMTPException:
        report['code'] = 'SMTP_UNAVAILABLE'
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env-file', required=True, type=Path)
    parser.add_argument('--report', type=Path)
    parser.add_argument('--send-test', action='store_true', help='Enviar una prueba únicamente al propio Gmail configurado; no confirma recepción.')
    args = parser.parse_args(argv)
    try:
        configuration = read_configuration(args.env_file)
        report = verify(configuration, send_test=args.send_test)
    except (ValueError, OSError, UnicodeError):
        report = {'kind': 'gmail-smtp-connection', 'code': 'PRIVATE_CONFIGURATION_REQUIRED',
                  'authenticated': False, 'messageSent': False, 'deliveryVerified': False}
    if args.report:
        try:
            if args.report.resolve() == args.env_file.resolve() or args.report.is_symlink():
                raise ValueError('Invalid report path')
            with args.report.open('x', encoding='utf-8') as output:
                json.dump(report, output, indent=2)
                output.write('\n')
        except (ValueError, OSError):
            print(json.dumps({'code': 'REPORT_NOT_WRITTEN', 'messageSent': False}))
            return 1
    print(json.dumps(report))
    return 0 if report.get('code') in {'AUTHENTICATED', 'TEST_ACCEPTED'} else 1


if __name__ == '__main__':
    raise SystemExit(main())
