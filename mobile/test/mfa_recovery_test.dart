import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:credential_wallet/core/mfa_recovery.dart';
import 'package:credential_wallet/core/navigation.dart';
import 'package:credential_wallet/core/session.dart';
import 'package:credential_wallet/features/auth/mfa_recovery_page.dart';

import 'support/fake_api.dart';

const id = '00000000-0000-4000-8000-000000000024';
final token = 'A' * 43;
final ticket = MfaRecoveryTicket(id, token);
Map<String, dynamic> status({String state = 'APPROVED', int approvals = 2}) => {
  'id': id,
  'status': state,
  'approvals': approvals,
  'expiresAt': '2027-01-02T12:00:00Z',
};

void main() {
  Future<void> tapVisible(WidgetTester tester, String text) async {
    FocusManager.instance.primaryFocus?.unfocus();
    tester.testTextInput.hide();
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text(text));
    await tester.pumpAndSettle();
    await tester.tap(find.text(text));
    await tester.pumpAndSettle();
  }

  test(
    'private ticket parsing rejects URLs and diagnostic text is redacted',
    () {
      expect(MfaRecoveryTicket.parse(ticket.code)?.token, token);
      expect(
        MfaRecoveryTicket.parse('https://other.invalid/${ticket.code}'),
        isNull,
      );
      expect(MfaRecoveryTicket.parse('$id.short'), isNull);
      expect(ticket.toString(), isNot(contains(token)));
      expect(
        MfaRecoveryTicketStorage('https://a.test').key,
        isNot(MfaRecoveryTicketStorage('https://b.test').key),
      );
    },
  );
  test('MFA recovery uses POST bodies without a bearer or an authenticated session', () async {
    final adapter = RoutingAdapter(
      (r) => jsonResponse(
        r.path.endsWith('/request')
            ? {'id': id, 'recoveryToken': token}
            : status(),
      ),
    );
    final api = fakeApi(adapter);
    final client = MfaRecoveryClient(api);
    final started = await client.request('first-factor-challenge');
    await client.status(started);
    await client.setup(started, 'private-password');
    await client.confirm(started, 'private-password', '123456');
    expect(api.session.signedIn, isFalse);
    for (final request in adapter.requests) {
      expect(request.uri.toString(), isNot(contains(token)));
      expect(request.headers.containsKey('Authorization'), isFalse);
      expect(request.method, 'POST');
    }
    expect(adapter.requests.last.data['recoveryToken'], token);
  });
  test(
    'only global superadministrators can open the reviewer module',
    () async {
      final session = AcademicSession(FakeStorage());
      expect(accessRedirect(session, '/recover-mfa'), isNull);
      expect(accessRedirect(session, '/platform/mfa-recovery'), '/login');
      await session.save('root', access: access('SUPER_ADMIN'));
      expect(accessRedirect(session, '/platform/mfa-recovery'), isNull);
      await session.save('student', access: access('STUDENT'));
      expect(accessRedirect(session, '/platform/mfa-recovery'), '/history');
      await session.save(
        'tenant',
        access: access('TENANT_ADMIN', tenant: 'tenant-a'),
      );
      expect(accessRedirect(session, '/platform/mfa-recovery'), '/institution');
    },
  );
  testWidgets('owner saves backups before the recovered session is persisted', (
    tester,
  ) async {
    final adapter = RoutingAdapter(
      (r) => jsonResponse(switch (r.path) {
        '/api/auth/mfa/account-recovery/status' => status(),
        '/api/auth/mfa/account-recovery/setup' => {
          'secret': 'ABCDEFGHIJKLMNOP',
          'otpauthUri': 'otpauth://totp/test?secret=ABCDEFGHIJKLMNOP',
          'expiresAt': '2027-01-02T12:00:00Z',
        },
        '/api/auth/mfa/account-recovery/confirm' => {
          'session': {
            'token': 'recovered',
            'role': 'TENANT_ADMIN',
            'tenantId': 'tenant-a',
          },
          'recoveryCodes': ['REC-private-backup'],
        },
        _ => access('TENANT_ADMIN', tenant: 'tenant-a'),
      }),
    );
    final api = fakeApi(adapter), store = FakeStorage();
    final router = GoRouter(
      initialLocation: '/recover-mfa',
      routes: [
        GoRoute(
          path: '/recover-mfa',
          builder: (context, state) => MfaRecoveryPage(
            api: api,
            initialTicket: ticket,
            ticketStorage: store,
          ),
        ),
        GoRoute(
          path: '/institution',
          builder: (context, state) =>
              const Scaffold(body: Text('Panel recuperado')),
        ),
      ],
    );
    addTearDown(router.dispose);
    await tester.pumpWidget(MaterialApp.router(routerConfig: router));
    await tester.pumpAndSettle();
    expect(api.session.signedIn, isFalse);
    expect(store.value, ticket.code);
    final password = find.widgetWithText(TextField, 'Contraseña actual');
    await tester.enterText(password, 'OwnerPassword123!');
    await tapVisible(tester, 'Preparar autenticador');
    await tester.scrollUntilVisible(
      password,
      150,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    await tester.enterText(password, 'OwnerPassword123!');
    final otp = find.widgetWithText(TextField, 'Código del nuevo autenticador');
    await tester.scrollUntilVisible(
      otp,
      150,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    await tester.enterText(otp, '123456');
    await tapVisible(tester, 'Confirmar y recuperar acceso');
    expect(api.session.signedIn, isFalse);
    expect(find.text('REC-private-backup'), findsOneWidget);
    expect(store.value, isNull);
    await tapVisible(tester, 'Ya guardé los códigos; ingresar');
    expect(api.session.signedIn, isTrue);
    expect(find.text('Panel recuperado'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
