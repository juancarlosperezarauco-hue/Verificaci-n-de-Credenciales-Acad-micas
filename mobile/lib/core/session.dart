import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

abstract interface class TokenStorage {
  Future<String?> read();
  Future<void> write(String value);
  Future<void> delete();
}

class SecureTokenStorage implements TokenStorage {
  final FlutterSecureStorage storage;
  SecureTokenStorage([FlutterSecureStorage? storage])
    : storage = storage ?? const FlutterSecureStorage();
  static const key = 'academic_student_session';
  @override
  Future<String?> read() => storage.read(key: key);
  @override
  Future<void> write(String value) => storage.write(key: key, value: value);
  @override
  Future<void> delete() => storage.delete(key: key);
}

class AcademicSession extends ChangeNotifier {
  final TokenStorage storage;
  AcademicSession(this.storage);
  String? _token;
  String role = 'STUDENT';
  String? tenantId;
  String? userId;
  String? email;
  String? institutionName;
  Set<String> permissions = {};
  bool onboarding = false;
  bool sessionExpired = false;
  String? get token => _token;
  bool get signedIn => _token != null;
  bool get isStudent => role == 'STUDENT';
  bool get isPlatform => role == 'SUPER_ADMIN';
  bool get isTenant => signedIn && !isStudent && !isPlatform;
  bool can(String permission) => signedIn && permissions.contains(permission);
  String get home => isStudent
      ? '/history'
      : isPlatform
      ? '/platform'
      : '/institution';
  Future<void> restore() async {
    final raw = await storage.read();
    if (raw == null) return;
    try {
      final value = jsonDecode(raw) as Map<String, dynamic>;
      _apply(value);
    } catch (_) {
      // Legacy token-only sessions must sign in again to obtain current access.
      await clear();
      return;
    }
    notifyListeners();
  }

  Future<void> save(String token, {Map<String, dynamic>? access}) async {
    if (token.isEmpty) throw ArgumentError('Sesión vacía.');
    final value = <String, dynamic>{
      'role': 'STUDENT',
      ...?access,
      'token': token,
    };
    _validate(value);
    // Write first: a failure to store a credential must never authenticate.
    await storage.write(jsonEncode(value));
    _apply(value);
    notifyListeners();
  }

  void _apply(Map<String, dynamic> value) {
    _validate(value);
    sessionExpired = false;
    _token = value['token'] as String;
    role = value['role'] as String;
    tenantId = value['tenantId'] as String?;
    userId = value['userId'] as String?;
    email = value['email'] as String?;
    institutionName = value['institutionName'] as String?;
    permissions = (value['permissions'] as List<dynamic>? ?? [])
        .cast<String>()
        .toSet();
    onboarding = value['onboarding'] == true;
  }

  void _validate(Map<String, dynamic> value) {
    final token = value['token'];
    final nextRole = value['role'];
    if (token is! String ||
        token.isEmpty ||
        nextRole is! String ||
        !{
          'STUDENT',
          'SUPER_ADMIN',
          'TENANT_ADMIN',
          'ADMIN',
          'CUSTOM',
          'ISSUER',
          'AUDITOR',
        }.contains(nextRole)) {
      throw const FormatException('Sesión no válida.');
    }
    for (final key in ['tenantId', 'userId', 'email', 'institutionName']) {
      if (value[key] != null && value[key] is! String) {
        throw const FormatException('Datos de sesión no válidos.');
      }
    }
    final entries = value['permissions'];
    if (entries != null &&
        (entries is! List || entries.any((p) => p is! String))) {
      throw const FormatException('Permisos no válidos.');
    }
    if ({'STUDENT', 'SUPER_ADMIN'}.contains(nextRole) &&
            value['tenantId'] != null ||
        !{'STUDENT', 'SUPER_ADMIN'}.contains(nextRole) &&
            (value['tenantId'] is! String ||
                (value['tenantId'] as String).isEmpty)) {
      throw const FormatException(
        'La cuenta no corresponde a esta organización.',
      );
    }
  }

  Future<void> clear({bool expired = false}) async {
    _token = null;
    sessionExpired = expired;
    permissions = {};
    tenantId = null;
    userId = null;
    email = null;
    institutionName = null;
    role = 'STUDENT';
    onboarding = false;
    notifyListeners();
    await storage.delete();
  }
}
