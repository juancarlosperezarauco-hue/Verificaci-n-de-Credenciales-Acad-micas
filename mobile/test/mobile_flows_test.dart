import 'dart:typed_data';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:credential_wallet/app.dart';
import 'package:credential_wallet/core/api.dart';
import 'package:credential_wallet/features/auth/login_page.dart';
import 'package:credential_wallet/shared/documents.dart';

import 'support/fake_api.dart';

Finder field(String label) => find.widgetWithText(TextFormField, label);

RoutingAdapter routes({bool mfa = false}) => RoutingAdapter(
  (r) => jsonResponse(switch (r.path) {
    '/api/auth/student/register' || '/api/auth/student/login' => {
      'token': 'student-token',
      'role': 'STUDENT',
      'tenantId': null,
    },
    '/api/auth/login' =>
      mfa
          ? {
              'mfaRequired': true,
              'challengeToken': 'challenge',
              'expiresAt': '2026-12-01T00:00:00Z',
            }
          : {
              'token': 'tenant-token',
              'role': 'TENANT_ADMIN',
              'tenantId': 'tenant-a',
              'institutionName': 'Instituto de prueba',
            },
    '/api/auth/mfa/verify' => {
      'token': 'tenant-token',
      'role': 'TENANT_ADMIN',
      'tenantId': 'tenant-a',
      'institutionName': 'Instituto de prueba',
    },
    '/api/access/me' =>
      r.headers['Authorization'] == 'Bearer student-token'
          ? access('STUDENT')
          : access(
              'TENANT_ADMIN',
              tenant: 'tenant-a',
              permissions: [
                'ORGANIZATION_VIEW',
                'STUDENT_VIEW',
                'CREDENTIAL_VIEW',
              ],
            ),
    '/api/me/credentials/filters' => {
      'institutions': [],
      'types': [],
      'years': [],
    },
    '/api/me/credentials/page' => {'items': [], 'total': 0},
    '/api/institution/dashboard' => {
      'linkedStudents': 2,
      'credentials': 3,
      'issued': 1,
      'drafts': 2,
      'recent': [],
    },
    '/api/institution/status' => {'status': 'ACTIVE', 'slug': 'instituto-a'},
    _ => {},
  }),
);

void main() {
  testWidgets(
    'student signup asks only email and passwords then opens the private history',
    (tester) async {
      final adapter = routes(), api = fakeApi(routes());
      // Use a single adapter so the assertion inspects the actual app requests.
      final actual = fakeApi(adapter);
      await tester.pumpWidget(CredentialApp(api: actual));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Crear cuenta de estudiante'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Crear cuenta de estudiante'));
      await tester.pumpAndSettle();
      expect(field('Número de documento'), findsNothing);
      expect(field('Nombre completo'), findsNothing);
      await tester.enterText(
        field('Correo electrónico'),
        'student@example.test',
      );
      await tester.enterText(field('Contraseña'), 'Test-password-123');
      await tester.enterText(
        field('Repite la contraseña'),
        'Test-password-123',
      );
      await tester.ensureVisible(find.text('Crear cuenta').last);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Crear cuenta').last);
      await tester.pumpAndSettle();
      expect(actual.session.signedIn, isTrue);
      expect(find.text('Mi expediente'), findsOneWidget);
      expect(find.text('No hay documentos con estos filtros.'), findsOneWidget);
      expect(
        adapter.requests
            .where((r) => r.path == '/api/auth/student/register')
            .single
            .data
            .keys
            .toSet(),
        {'email', 'password'},
      );
      expect(tester.takeException(), isNull);
      api.dio.close();
    },
  );
  testWidgets(
    'institution login exposes its organization field and opens the institutional dashboard',
    (tester) async {
      final api = fakeApi(routes());
      await tester.pumpWidget(CredentialApp(api: api));
      await tester.pumpAndSettle();
      await tester.tap(find.byType(DropdownButtonFormField<String>));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Institución y equipo').last);
      await tester.pumpAndSettle();
      await tester.enterText(
        field('Identificador de la organización'),
        'instituto-a',
      );
      await tester.enterText(field('Correo electrónico'), 'admin@example.test');
      await tester.enterText(field('Contraseña'), 'Test-password-123');
      await tester.ensureVisible(find.text('Ingresar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ingresar'));
      await tester.pumpAndSettle();
      expect(find.text('Panel institucional'), findsOneWidget);
      expect(find.text('Instituto de prueba'), findsOneWidget);
      expect(api.session.isStudent, isFalse);
      expect(find.text('Gestionar estudiantes'), findsOneWidget);
      expect(tester.takeException(), isNull);
    },
  );
  testWidgets(
    'MFA prompts for a second factor before opening any institution data',
    (tester) async {
      final api = fakeApi(routes(mfa: true));
      await tester.pumpWidget(CredentialApp(api: api));
      await tester.pumpAndSettle();
      await tester.tap(find.byType(DropdownButtonFormField<String>));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Institución y equipo').last);
      await tester.pumpAndSettle();
      await tester.enterText(
        field('Identificador de la organización'),
        'instituto-a',
      );
      await tester.enterText(field('Correo electrónico'), 'admin@example.test');
      await tester.enterText(field('Contraseña'), 'Test-password-123');
      await tester.ensureVisible(find.text('Ingresar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ingresar'));
      await tester.pumpAndSettle();
      expect(api.session.signedIn, isFalse);
      expect(find.text('Panel institucional'), findsNothing);
      expect(field('Código de verificación'), findsOneWidget);
      await tester.enterText(field('Código de verificación'), '123456');
      await tester.tap(find.text('Confirmar acceso'));
      await tester.pumpAndSettle();
      expect(api.session.signedIn, isTrue);
      expect(find.text('Panel institucional'), findsOneWidget);
      expect(tester.takeException(), isNull);
    },
  );
  testWidgets(
    'email validation accepts a normal email and prevents empty passwords',
    (tester) async {
      final adapter = routes(), api = fakeApi(routes());
      final actual = fakeApi(adapter);
      await tester.pumpWidget(MaterialApp(home: LoginPage(api: actual)));
      await tester.pumpAndSettle();
      await tester.enterText(
        field('Correo electrónico'),
        'student@example.test',
      );
      await tester.ensureVisible(find.text('Ingresar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ingresar'));
      await tester.pumpAndSettle();
      expect(find.text('Escribe un correo válido.'), findsNothing);
      expect(find.text('Escribe tu contraseña.'), findsOneWidget);
      expect(adapter.requests, isEmpty);
      api.dio.close();
    },
  );
  test('multipart uploads identify their content rather than trusting a selected filename', () {
    expect(
      NativeFile(
        'fake.jpg',
        Uint8List.fromList('%PDF-1.7'.codeUnits),
      ).part().contentType.toString(),
      'application/pdf',
    );
    expect(
      () => NativeFile(
        'fake.pdf',
        Uint8List.fromList('not-a-document'.codeUnits),
      ).part(),
      throwsA(isA<InputError>()),
    );
  });
}
