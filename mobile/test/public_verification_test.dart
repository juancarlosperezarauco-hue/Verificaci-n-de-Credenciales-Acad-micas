import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';
import 'package:credential_wallet/features/verify/verify_page.dart';
import 'package:credential_wallet/shared/documents.dart';

import 'support/fake_api.dart';

final code = 'CRED-${'A' * 32}';
Map<String, dynamic> credential() => {
  'verificationCode': code,
  'title': 'Diploma ficticio vigente',
  'holderName': 'Estudiante ficticio',
  'organization': 'Institución ficticia',
  'status': 'ISSUED',
  'issuerStatus': 'ACTIVE',
  'testSignature': true,
};

Future<void> openVerifier(WidgetTester tester, RoutingAdapter adapter) async {
  final api = fakeApi(adapter);
  final router = GoRouter(
    initialLocation: '/verify',
    routes: [
      GoRoute(
        path: '/verify',
        builder: (_, _) => VerifyPage(api: api, initialCode: code),
      ),
    ],
  );
  addTearDown(router.dispose);
  addTearDown(api.dio.close);
  await tester.pumpWidget(MaterialApp.router(routerConfig: router));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets(
    'editing to invalid input removes the old credential before any new request',
    (tester) async {
      final adapter = RoutingAdapter((_) => jsonResponse(credential()));
      await openVerifier(tester, adapter);
      expect(find.text('Diploma ficticio vigente'), findsOneWidget);
      await tester.enterText(find.byType(TextField), 'invalid-code');
      await tester.pump();
      expect(find.text('Diploma ficticio vigente'), findsNothing);
      await tester.tap(find.text('Consultar'));
      await tester.pumpAndSettle();
      expect(
        find.textContaining('Escribe un código CRED válido'),
        findsOneWidget,
      );
      expect(adapter.requests.length, 1);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'a network failure clears the previous result and permits a fresh retry',
    (tester) async {
      var calls = 0;
      final adapter = RoutingAdapter((_) {
        calls++;
        return calls == 2
            ? jsonResponse({}, status: 503)
            : jsonResponse(credential());
      });
      await openVerifier(tester, adapter);
      await tester.tap(find.text('Consultar'));
      await tester.pumpAndSettle();
      expect(find.text('Diploma ficticio vigente'), findsNothing);
      expect(find.textContaining('Revisa tu conexión'), findsOneWidget);
      await tester.tap(find.text('Consultar'));
      await tester.pumpAndSettle();
      expect(find.text('Diploma ficticio vigente'), findsOneWidget);
      expect(find.textContaining('Revisa tu conexión'), findsNothing);
      expect(adapter.requests.length, 3);
    },
  );

  for (final scenario in [
    'valid',
    'wrong-file',
    'wrong-signer',
    'partial-signature',
  ]) {
    testWidgets(
      'PDF verification separates file, signer and signature coverage: $scenario',
      (tester) async {
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(
              NativeDocuments.channel,
              (_) async => {
                'name': 'certificate.pdf',
                'bytes': Uint8List.fromList('%PDF-1.7 test'.codeUnits),
              },
            );
        addTearDown(
          () => TestDefaultBinaryMessengerBinding
              .instance
              .defaultBinaryMessenger
              .setMockMethodCallHandler(NativeDocuments.channel, null),
        );
        final adapter = RoutingAdapter(
          (request) => jsonResponse(
            request.method == 'GET'
                ? credential()
                : {
                    'hashMatches': scenario != 'wrong-file',
                    'registryStatus': 'ISSUED',
                    'issuerStatus': 'ACTIVE',
                    'testSignature': true,
                    'signature': {
                      'status': 'VALID',
                      'cryptographicValid': true,
                      'coversWholeDocument': scenario != 'partial-signature',
                      'signerMatches': scenario != 'wrong-signer',
                      'certificateCurrentlyValid': true,
                    },
                  },
          ),
        );
        await openVerifier(tester, adapter);
        final compare = find.text('Comprobar mi PDF (hasta 5 MiB)');
        await tester.ensureVisible(compare);
        await tester.pumpAndSettle();
        await tester.tap(compare);
        await tester.pumpAndSettle();
        expect(find.text('Comprobación del archivo'), findsOneWidget);
        final description = tester
            .widget<Text>(
              find
                  .descendant(
                    of: find.byType(AlertDialog),
                    matching: find.byType(Text),
                  )
                  .at(1),
            )
            .data!;
        if (scenario == 'valid') {
          expect(
            description,
            contains('Firma íntegra y firmante coincidente.'),
          );
        } else {
          expect(
            description,
            isNot(contains('Firma íntegra y firmante coincidente.')),
          );
          expect(
            description,
            contains(
              scenario == 'wrong-file' ? 'no corresponde' : 'Firma inválida',
            ),
          );
        }
        expect(description, contains('Certificado de firma de prueba.'));
        expect(
          adapter.requests.last.headers.containsKey('Authorization'),
          false,
        );
        expect(
          adapter.requests.last.path,
          '/api/public/credentials/$code/check-document',
        );
        expect(tester.takeException(), isNull);
      },
    );
  }
}
