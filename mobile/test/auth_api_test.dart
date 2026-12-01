import 'dart:async';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:credential_wallet/core/session.dart';

import 'support/fake_api.dart';

void main() {
  test('institution login sends slug and validates server access before persisting', () async {
    final adapter = RoutingAdapter(
      (r) => jsonResponse(
        r.path == '/api/access/me'
            ? access(
                'TENANT_ADMIN',
                tenant: 'tenant-a',
                permissions: ['STUDENT_VIEW'],
              )
            : {
                'token': 'new-token',
                'role': 'TENANT_ADMIN',
                'tenantId': 'tenant-a',
                'institutionName': 'Instituto de prueba',
              },
      ),
    );
    final api = fakeApi(adapter);
    await api.login(
      'admin@example.test',
      'test-password',
      account: 'INSTITUTION',
      organizationSlug: 'instituto-a',
    );
    expect(adapter.requests.first.path, '/api/auth/login');
    expect(adapter.requests.first.data['organizationSlug'], 'instituto-a');
    expect(
      adapter.requests.first.headers.containsKey('Authorization'),
      isFalse,
    );
    expect(adapter.requests.last.headers['Authorization'], 'Bearer new-token');
    expect(api.session.can('STUDENT_VIEW'), isTrue);
    expect(api.session.home, '/institution');
  });
  test('a tenant mismatch never creates a local session', () async {
    final adapter = RoutingAdapter(
      (r) => jsonResponse(
        r.path == '/api/access/me'
            ? access('TENANT_ADMIN', tenant: 'tenant-b')
            : {'token': 'test', 'role': 'TENANT_ADMIN', 'tenantId': 'tenant-a'},
      ),
    );
    final api = fakeApi(adapter);
    await expectLater(
      api.login(
        'a@b.test',
        'test',
        account: 'INSTITUTION',
        organizationSlug: 'a',
      ),
      throwsStateError,
    );
    expect(api.session.signedIn, isFalse);
  });
  test(
    'MFA challenge stays unauthenticated until the second factor is verified',
    () async {
      final adapter = RoutingAdapter(
        (r) => jsonResponse(switch (r.path) {
          '/api/auth/login' => {
            'mfaRequired': true,
            'challengeToken': 'challenge',
            'expiresAt': '2026-12-01T00:00:00Z',
          },
          '/api/auth/mfa/verify' => {
            'token': 'mfa-token',
            'role': 'TENANT_ADMIN',
            'tenantId': 'tenant-a',
          },
          _ => access('TENANT_ADMIN', tenant: 'tenant-a'),
        }),
      );
      final api = fakeApi(adapter);
      final challenge = await api.login(
        'a@b.test',
        'test',
        account: 'INSTITUTION',
        organizationSlug: 'a',
      );
      expect(challenge!['mfaRequired'], isTrue);
      expect(api.session.signedIn, isFalse);
      expect(adapter.requests.length, 1);
      await api.verifyMfa('challenge', '123456');
      expect(api.session.signedIn, isTrue);
      expect(adapter.requests[1].headers.containsKey('Authorization'), isFalse);
    },
  );
  test('student registration only sends email and password; profile is a later step', () async {
    final adapter = RoutingAdapter(
      (r) => jsonResponse(
        r.path == '/api/access/me'
            ? access('STUDENT')
            : {'token': 'student', 'role': 'STUDENT', 'tenantId': null},
      ),
    );
    final api = fakeApi(adapter);
    await api.registerStudent('student@example.test', 'test-password');
    expect(adapter.requests.first.path, '/api/auth/student/register');
    expect((adapter.requests.first.data as Map).keys.toSet(), {
      'email',
      'password',
    });
    expect(api.session.home, '/history');
  });
  test('platform login is separate and never requests a tenant slug', () async {
    final adapter = RoutingAdapter(
      (r) => jsonResponse(
        r.path == '/api/access/me'
            ? access('SUPER_ADMIN')
            : {'token': 'platform', 'role': 'SUPER_ADMIN', 'tenantId': null},
      ),
    );
    final api = fakeApi(adapter);
    await api.login('platform@example.test', 'test', account: 'SUPER_ADMIN');
    expect(adapter.requests.first.path, '/api/auth/platform/login');
    expect(
      (adapter.requests.first.data as Map).containsKey('organizationSlug'),
      isFalse,
    );
    expect(api.session.home, '/platform');
  });
  test(
    'late 401 from an old session does not clear a newly authenticated account',
    () async {
      final pending = Completer<ResponseBody>(), started = Completer<void>();
      final adapter = RoutingAdapter((r) {
        started.complete();
        return pending.future;
      });
      final s = AcademicSession(FakeStorage());
      await s.save('old');
      final api = fakeApi(adapter, session: s);
      final request = api.profile();
      final expectation = expectLater(request, throwsA(isA<DioException>()));
      await started.future;
      await s.save('new');
      pending.complete(
        jsonResponse({'code': 'AUTHENTICATION_REQUIRED'}, status: 401),
      );
      await expectation;
      expect(s.token, 'new');
    },
  );
  test('institution PDF downloads use the institutional endpoint and bearer without tenant overrides', () async {
    final bytes = Uint8List.fromList('%PDF-1.7 test'.codeUnits);
    final adapter = RoutingAdapter(
      (r) => ResponseBody.fromBytes(
        bytes,
        200,
        headers: {
          Headers.contentTypeHeader: ['application/pdf'],
        },
      ),
    );
    final api = fakeApi(adapter);
    await api.session.save(
      'test',
      access: access('TENANT_ADMIN', tenant: 'tenant-a'),
    );
    await api.document(
      '00000000-0000-4000-8000-000000000001',
      institution: true,
    );
    expect(
      adapter.requests.single.path,
      '/api/credentials/00000000-0000-4000-8000-000000000001/document',
    );
    expect(adapter.requests.single.queryParameters, isEmpty);
    expect(adapter.requests.single.headers['Authorization'], 'Bearer test');
  });
}
