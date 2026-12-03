import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';
import 'package:dio/dio.dart';
import 'package:credential_wallet/core/api.dart';
import 'package:credential_wallet/core/credential_sharing.dart';
import 'package:credential_wallet/core/navigation.dart';
import 'package:credential_wallet/core/session.dart';
import 'package:credential_wallet/features/sharing/public_sharing_page.dart';
import 'package:credential_wallet/features/sharing/student_sharing_page.dart';

import 'support/fake_api.dart';

final token = 'a' * 43;
Map<String, dynamic> candidate(String id) => {
  'credentialId': id,
  'organization': 'Institución ficticia',
  'holderName': 'Estudiante ficticio',
  'credentialType': 'DIPLOMA',
  'title': 'Diploma $id',
  'status': 'ISSUED',
};
void main() {
  test(
    'extracts shared proof without trusting or following the scanned host',
    () {
      expect(
        credentialShareToken(
          'https://someone.example/shared-credentials#token=$token',
        ),
        token,
      );
      expect(credentialShareToken('SHARE-$token'), token);
      expect(
        credentialShareUrl('https://academic.example', token),
        'https://academic.example/shared-credentials#token=$token',
      );
      for (final raw in [
        'https://someone.example/student/account#token=$token',
        'https://someone.example/shared-credentials?token=$token',
        'javascript:$token',
        '$token!',
        'https://someone.example/shared-credentials#%zz',
      ]) {
        expect(credentialShareToken(raw), isNull);
      }
    },
  );
  test('selection deduplicates and rejects more than 200 without losing previous choices', () {
    final selection = CredentialSelection();
    selection.add([candidate('a'), candidate('b')]);
    selection.add([candidate('a')]);
    expect(selection.items.length, 2);
    expect(
      () => selection.add(List.generate(200, (i) => candidate('new$i'))),
      throwsA(isA<InputError>()),
    );
    expect(selection.items.length, 2);
    selection.remove('a');
    expect(selection.contains('a'), false);
    final row = candidate('c');
    selection.add([row]);
    row['title'] = 'modified';
    expect(selection.items.last['title'], 'Diploma c');
    selection.clear();
    expect(selection.items, isEmpty);
  });
  test('shared view is public while selection management is restricted to students', () async {
    final session = AcademicSession(FakeStorage());
    expect(accessRedirect(session, '/shared-credentials'), isNull);
    expect(accessRedirect(session, '/share'), '/login');
    await session.save('student', access: access('STUDENT'));
    expect(accessRedirect(session, '/share'), isNull);
    await session.save('tenant', access: access('TENANT_ADMIN', tenant: 'org'));
    expect(accessRedirect(session, '/share'), session.home);
    expect(accessRedirect(session, '/shared-credentials'), isNull);
  });
  test('shared proof uses a same-server POST body without JWT, URL token or profile lookup', () async {
    final adapter = RoutingAdapter(
      (_) => jsonResponse({'items': [], 'expiresAt': null}),
    );
    final api = fakeApi(adapter);
    await api.session.save('private-jwt', access: access('STUDENT'));
    await api.sharedCredentials(token);
    final request = adapter.requests.single;
    expect(request.method, 'POST');
    expect(request.path, '/api/public/credential-shares/view');
    expect(request.data, {'token': token});
    expect(request.queryParameters, isEmpty);
    expect(request.headers.containsKey('Authorization'), false);
    expect(request.uri.host, 'academic.example.test');
  });
  test(
    'shared PDF download remains proof-scoped and rejects a non-PDF response',
    () async {
      final adapter = RoutingAdapter(
        (_) => ResponseBody.fromString('not a PDF', 200),
      );
      final api = fakeApi(adapter);
      await expectLater(
        api.sharedDocument(token, 'credential'),
        throwsA(isA<InputError>()),
      );
      expect(adapter.requests.single.method, 'POST');
      expect(adapter.requests.single.data, {'token': token});
      expect(
        adapter.requests.single.path,
        '/api/public/credential-shares/documents/credential',
      );
    },
  );
  testWidgets(
    'public screen shows selected documents only and never offers editing',
    (tester) async {
      final adapter = RoutingAdapter(
        (r) => jsonResponse({
          'items': [
            {
              ...candidate('a'),
              'issuerStatus': 'ACTIVE',
              'verificationCode': 'CRED-test',
              'signatureRecorded': false,
              'testSignature': false,
            },
          ],
          'expiresAt': null,
        }),
      );
      final api = fakeApi(adapter);
      final router = GoRouter(
        initialLocation: '/shared-credentials',
        routes: [
          GoRoute(
            path: '/shared-credentials',
            builder: (_, _) => PublicSharingPage(api: api, initialToken: token),
          ),
        ],
      );
      await tester.pumpWidget(MaterialApp.router(routerConfig: router));
      await tester.pumpAndSettle();
      expect(find.text('Diploma a'), findsOneWidget);
      expect(find.text('Descargar PDF original'), findsOneWidget);
      expect(find.textContaining('Editar'), findsNothing);
      expect(adapter.requests.length, 1);
      expect(
        adapter.requests.single.path,
        '/api/public/credential-shares/view',
      );
      await tester.pumpWidget(const SizedBox());
      router.dispose();
    },
  );
  testWidgets(
    'student reviews explicit IDs and creates a QR with optional no expiry',
    (tester) async {
      final adapter = RoutingAdapter(
        (r) => jsonResponse(switch (r.path) {
          '/api/me/credentials/filters' => {
            'institutions': [],
            'years': [],
            'types': [],
          },
          '/api/me/credentials/page' => {
            'items': [candidate('a')],
            'total': 1,
          },
          '/api/me/credential-shares' =>
            r.method == 'POST'
                ? {'id': 'share', 'token': token, 'expiresAt': null, 'count': 1}
                : {'items': [], 'total': 0},
          _ => {},
        }),
      );
      final api = fakeApi(adapter);
      await api.session.save('student', access: access('STUDENT'));
      final router = GoRouter(
        initialLocation: '/share',
        routes: [
          GoRoute(
            path: '/share',
            builder: (_, _) => StudentSharingPage(api: api),
          ),
        ],
      );
      await tester.pumpWidget(MaterialApp.router(routerConfig: router));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Diploma a'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Diploma a'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Continuar con estos documentos'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Continuar con estos documentos'));
      await tester.pumpAndSettle();
      expect(adapter.requests.where((r) => r.method == 'POST'), isEmpty);
      await tester.scrollUntilVisible(
        find.text('Generar QR de esta selección'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Generar QR de esta selección'));
      await tester.pumpAndSettle();
      final request = adapter.requests.singleWhere((r) => r.method == 'POST');
      expect(jsonDecode(jsonEncode(request.data)), {
        'label': '',
        'credentialIds': ['a'],
        'expiresInDays': null,
      });
      await tester.scrollUntilVisible(
        find.text('Tu selección está lista'),
        -300,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('Tu selección está lista'), findsOneWidget);
      await tester.pumpWidget(const SizedBox());
      router.dispose();
    },
  );
}
