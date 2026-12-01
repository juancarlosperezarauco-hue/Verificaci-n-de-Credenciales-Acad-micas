import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'api.dart';
import 'session.dart';

const recoveryLabels = <String, String>{
  'PENDING_REVIEW': 'En revisión',
  'APPROVED': 'Aprobada',
  'REJECTED': 'Rechazada',
  'COMPLETED': 'Completada',
  'CANCELLED': 'Cancelada',
  'EXPIRED': 'Vencida',
};

class MfaRecoveryTicket {
  final String id, token;
  const MfaRecoveryTicket(this.id, this.token);
  String get code => '$id.$token';
  Map<String, dynamic> get proof => {'id': id, 'recoveryToken': token};
  static MfaRecoveryTicket? parse(String raw) {
    final match = RegExp(
      r'^([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\.([A-Za-z0-9_-]{43})$',
    ).firstMatch(raw.trim());
    return match == null ? null : MfaRecoveryTicket(match[1]!, match[2]!);
  }

  @override
  String toString() => 'MfaRecoveryTicket[redacted]';
}

/// Kept separate from the authenticated session and scoped to the selected server.
class MfaRecoveryTicketStorage implements TokenStorage {
  final FlutterSecureStorage storage;
  final String key;
  MfaRecoveryTicketStorage(String server, {FlutterSecureStorage? storage})
    : storage = storage ?? const FlutterSecureStorage(),
      key =
          'academic_mfa_recovery_${base64Url.encode(utf8.encode(Uri.parse(server).origin))}';
  @override
  Future<String?> read() => storage.read(key: key);
  @override
  Future<void> write(String value) => storage.write(key: key, value: value);
  @override
  Future<void> delete() => storage.delete(key: key);
}

class MfaRecoveryClient {
  static const base = '/api/auth/mfa/account-recovery';
  final AcademicApi api;
  MfaRecoveryClient(this.api);
  Future<MfaRecoveryTicket> request(String challenge) async {
    final result = await api.post('$base/request', {
      'challengeToken': challenge,
      'reason': 'BOTH_LOST',
    });
    final ticket = MfaRecoveryTicket.parse(
      '${result['id']}.${result['recoveryToken']}',
    );
    if (ticket == null) {
      throw const InputError('No se pudo abrir la recuperación.');
    }
    return ticket;
  }

  Future<Map<String, dynamic>> status(MfaRecoveryTicket ticket) =>
      api.post('$base/status', ticket.proof);
  Future<Map<String, dynamic>> setup(
    MfaRecoveryTicket ticket,
    String password,
  ) => api.post('$base/setup', {...ticket.proof, 'password': password});
  Future<Map<String, dynamic>> confirm(
    MfaRecoveryTicket ticket,
    String password,
    String code,
  ) => api.post('$base/confirm', {
    ...ticket.proof,
    'password': password,
    'code': code,
  });
  Future<void> cancel(MfaRecoveryTicket ticket, String password) async {
    await api.post('$base/cancel', {...ticket.proof, 'password': password});
  }

  Future<Map<String, dynamic>> cases(int page) => api.get(
    '/api/platform/security/mfa-account-recovery',
    query: {'page': page, 'size': 10},
  );
  Future<void> review(
    String id,
    String decision,
    String? method,
    bool confirmed,
    String password,
  ) async {
    await api.post(
      '/api/platform/security/mfa-account-recovery/${Uri.encodeComponent(id)}/reviews',
      {
        'decision': decision,
        'method': method,
        'identityConfirmed': confirmed,
        'password': password,
      },
    );
  }
}
