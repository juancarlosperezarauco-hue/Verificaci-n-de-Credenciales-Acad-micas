import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:credential_wallet/core/session.dart';
import 'package:credential_wallet/core/navigation.dart';

import 'support/fake_api.dart';

void main() {
  test('anonymous can verify, register and recover but cannot open private modules', () {
    final s = AcademicSession(FakeStorage());
    for (final path in [
      '/verify',
      '/scan',
      '/server',
      '/register/student',
      '/register/organization',
      '/recover',
    ]) {
      expect(accessRedirect(s, path), isNull);
    }
    for (final path in [
      '/history',
      '/institution',
      '/platform',
      '/students',
      '/team',
    ]) {
      expect(accessRedirect(s, path), '/login');
    }
  });
  test('student identity is global and never gains tenant screens', () async {
    final s = AcademicSession(FakeStorage());
    await s.save('token');
    for (final path in [
      '/profile',
      '/history',
      '/requests',
      '/identity',
      '/consents',
      '/notifications',
    ]) {
      expect(accessRedirect(s, path), isNull);
    }
    for (final path in [
      '/institution',
      '/students',
      '/credentials',
      '/organization',
      '/platform',
      '/team',
    ]) {
      expect(accessRedirect(s, path), '/history');
    }
  });
  test(
    'custom tenant roles see only modules matching server permissions',
    () async {
      final s = AcademicSession(FakeStorage());
      await s.save(
        'token',
        access: access(
          'CUSTOM',
          tenant: 'tenant-a',
          permissions: ['REQUEST_VIEW', 'REQUEST_REVIEW'],
        ),
      );
      expect(accessRedirect(s, '/requests'), isNull);
      for (final path in [
        '/history',
        '/students',
        '/credentials',
        '/team',
        '/platform',
        '/roles',
        '/identity',
      ]) {
        expect(accessRedirect(s, path), '/institution');
      }
      expect(s.can('REQUEST_APPROVE'), isFalse);
    },
  );
  test('pending organizations can edit their profile and branding but cannot operate', () async {
    final s = AcademicSession(FakeStorage());
    await s.save(
      'token',
      access: access(
        'TENANT_ADMIN',
        tenant: 'tenant-a',
        permissions: ['ORGANIZATION_VIEW', 'STUDENT_VIEW'],
        onboarding: true,
      ),
    );
    expect(accessRedirect(s, '/organization'), isNull);
    expect(accessRedirect(s, '/branding'), isNull);
    for (final path in ['/students', '/institution', '/credentials', '/team']) {
      expect(accessRedirect(s, path), '/organization');
    }
    expect(accessRedirect(s, '/verify'), isNull);
  });
  test('platform administrator has no tenant access', () async {
    final s = AcademicSession(FakeStorage());
    await s.save('token', access: access('SUPER_ADMIN'));
    expect(s.tenantId, isNull);
    expect(accessRedirect(s, '/platform'), isNull);
    for (final path in [
      '/students',
      '/history',
      '/credentials',
      '/team',
      '/organization',
    ]) {
      expect(accessRedirect(s, path), '/platform');
    }
  });
  test(
    'role and access metadata survive secure storage without a password',
    () async {
      final store = FakeStorage(), s = AcademicSession(FakeStorage());
      final first = AcademicSession(store);
      await first.save(
        'token',
        access: access(
          'CUSTOM',
          tenant: 'tenant-a',
          permissions: ['STUDENT_VIEW'],
        ),
      );
      await s.clear();
      final restored = AcademicSession(store);
      await restored.restore();
      expect(restored.role, 'CUSTOM');
      expect(restored.tenantId, 'tenant-a');
      expect(restored.can('STUDENT_VIEW'), isTrue);
      expect(jsonDecode(store.value!).containsKey('password'), isFalse);
      await restored.clear();
      expect(restored.can('STUDENT_VIEW'), isFalse);
      expect(restored.tenantId, isNull);
      expect(store.value, isNull);
    },
  );
  test('legacy or corrupt storage requires login and is erased', () async {
    for (final raw in [
      'legacy-token',
      '{}',
      '{"token":"x","role":"OWNER"}',
      '{"token":"x","role":"TENANT_ADMIN"}',
    ]) {
      final store = FakeStorage()..value = raw;
      final s = AcademicSession(store);
      await s.restore();
      expect(s.signedIn, isFalse);
      expect(store.value, isNull);
    }
  });
  test(
    'invalid session data is rejected before storing or authenticating',
    () async {
      final store = FakeStorage(), s = AcademicSession(FakeStorage());
      final target = AcademicSession(store);
      await expectLater(
        target.save('token', access: access('STUDENT', tenant: 'tenant-a')),
        throwsFormatException,
      );
      expect(target.signedIn, isFalse);
      expect(store.value, isNull);
      await expectLater(
        s.save(
          'token',
          access: {
            'role': 'STUDENT',
            'permissions': [42],
          },
        ),
        throwsFormatException,
      );
      expect(s.signedIn, isFalse);
    },
  );
}
