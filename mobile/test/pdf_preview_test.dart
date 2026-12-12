import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';
import 'package:credential_wallet/core/api.dart';
import 'package:credential_wallet/core/credential_sharing.dart';
import 'package:credential_wallet/features/verify/verify_page.dart';
import 'package:credential_wallet/shared/documents.dart';
import 'package:credential_wallet/shared/pdf_preview.dart';

import 'support/fake_api.dart';

const id = '00000000-0000-4000-8000-000000000001';
final code = 'CRED-${'A' * 32}';
final pdf = Uint8List.fromList('%PDF-1.7 test fixture'.codeUnits);
final pixel = base64Decode(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVQIHWP4z8DwHwAFgAI/ScLbtAAAAABJRU5ErkJggg==',
);

void main() {
  final nativeCalls = <MethodCall>[];
  setUp(() {
    nativeCalls.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(NativeDocuments.channel, (call) async {
          nativeCalls.add(call);
          return switch (call.method) {
            'openPdfPreview' => {'handle': 'preview-one', 'pages': 2},
            'renderPdfPage' => pixel,
            'savePdf' => false, // User cancelled the destination picker.
            _ => null,
          };
        });
  });
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(NativeDocuments.channel, null),
  );

  Future<void> show(
    WidgetTester tester,
    AcademicApi api,
    Future<Uint8List> Function() load,
  ) async {
    addTearDown(() async {
      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pumpAndSettle();
    });
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              onPressed: () =>
                  PdfPreviewPage.show(context, api, 'diploma.pdf', load),
              child: const Text('Abrir prueba'),
            ),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Abrir prueba'));
    await tester.pumpAndSettle();
  }

  testWidgets(
    'preview navigates bounded pages, reauthorizes download and releases the native document',
    (tester) async {
      final adapter = RoutingAdapter((_) => ResponseBody.fromBytes(pdf, 200));
      final api = fakeApi(adapter);
      await api.session.save('student-token', access: access('STUDENT'));
      await show(tester, api, () => api.document(id));
      expect(find.text('Página 1 de 2'), findsOneWidget);
      expect(find.byType(InteractiveViewer), findsOneWidget);
      expect(nativeCalls.where((c) => c.method == 'savePdf'), isEmpty);
      await tester.tap(find.byTooltip('Página siguiente'));
      await tester.pumpAndSettle();
      expect(find.text('Página 2 de 2'), findsOneWidget);
      expect(
        nativeCalls
            .where((c) => c.method == 'renderPdfPage')
            .map((c) => c.arguments['page']),
        [0, 1],
      );
      await tester.tap(find.byTooltip('Descargar PDF'));
      await tester.pumpAndSettle();
      expect(adapter.requests.length, 2);
      expect(
        adapter.requests.every(
          (r) =>
              r.path == '/api/me/credentials/$id/document' &&
              r.headers['Authorization'] == 'Bearer student-token',
        ),
        true,
      );
      expect(nativeCalls.where((c) => c.method == 'savePdf').length, 1);
      expect(
        find.text('PDF guardado en la ubicación que elegiste.'),
        findsNothing,
      );
      Navigator.of(tester.element(find.byType(PdfPreviewPage))).pop();
      await tester.pumpAndSettle();
      expect(nativeCalls.where((c) => c.method == 'closePdfPreview').length, 1);
      expect(find.text('Abrir prueba'), findsOneWidget);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'a revoked shared proof is checked again before download and cannot save cached bytes',
    (tester) async {
      var count = 0;
      final adapter = RoutingAdapter(
        (_) => ++count == 1
            ? ResponseBody.fromBytes(pdf, 200)
            : jsonResponse({}, status: 404),
      );
      final api = fakeApi(adapter);
      final token = 'a' * 43;
      await show(tester, api, () => api.sharedDocument(token, id));
      expect(find.text('Página 1 de 2'), findsOneWidget);
      await tester.tap(find.byTooltip('Descargar PDF'));
      await tester.pumpAndSettle();
      expect(nativeCalls.where((c) => c.method == 'savePdf'), isEmpty);
      expect(nativeCalls.where((c) => c.method == 'closePdfPreview').length, 1);
      expect(find.byType(Image), findsNothing);
      expect(
        adapter.requests.every(
          (r) =>
              r.path == '/api/public/credential-shares/documents/$id' &&
              r.data['token'] == token &&
              !r.headers.containsKey('Authorization'),
        ),
        true,
      );
    },
  );

  testWidgets('changing account closes the private preview', (tester) async {
    final api = fakeApi(
      RoutingAdapter((_) => ResponseBody.fromBytes(pdf, 200)),
    );
    await api.session.save('old-token', access: access('STUDENT'));
    await show(tester, api, () => api.document(id));
    await api.session.clear();
    await tester.pumpAndSettle();
    expect(find.text('Abrir prueba'), findsOneWidget);
    expect(nativeCalls.where((c) => c.method == 'closePdfPreview').length, 1);
    expect(tester.takeException(), isNull);
  });

  testWidgets('late private bytes are not rendered after account switch', (
    tester,
  ) async {
    final pending = Completer<Uint8List>();
    final api = fakeApi(RoutingAdapter((_) => jsonResponse({})));
    await api.session.save('old-token', access: access('STUDENT'));
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => TextButton(
            onPressed: () => PdfPreviewPage.show(
              context,
              api,
              'diploma.pdf',
              () => pending.future,
            ),
            child: const Text('Abrir prueba'),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Abrir prueba'));
    await tester.pump();
    await api.session.clear();
    await tester.pumpAndSettle();
    pending.complete(Uint8List.fromList(pdf));
    await tester.pumpAndSettle();
    expect(nativeCalls.where((c) => c.method == 'openPdfPreview'), isEmpty);
    expect(tester.takeException(), isNull);
  });

  testWidgets(
    'invalid PDF is rejected before native parsing and retry can load a valid file',
    (tester) async {
      var count = 0;
      final api = fakeApi(RoutingAdapter((_) => jsonResponse({})));
      await show(
        tester,
        api,
        () async => Uint8List.fromList(
          (++count == 1 ? 'not a PDF' : '%PDF-1.7 test').codeUnits,
        ),
      );
      expect(nativeCalls, isEmpty);
      expect(
        find.text('El archivo recibido no es un PDF válido.'),
        findsOneWidget,
      );
      await tester.tap(find.text('Reintentar vista previa'));
      await tester.pumpAndSettle();
      expect(find.text('Página 1 de 2'), findsOneWidget);
    },
  );

  for (final role in ['GUEST', 'STUDENT', 'TENANT_ADMIN']) {
    testWidgets(
      'individual QR PDF access is private and tenant checked: $role',
      (tester) async {
        final adapter = RoutingAdapter(
          (r) => r.path.startsWith('/api/public/')
              ? jsonResponse({
                  'verificationCode': code,
                  'credentialId': id,
                  'title': 'Diploma de prueba',
                  'organization': 'Institución de prueba',
                  'holderName': 'Persona ficticia',
                  'status': 'ISSUED',
                  'issuerStatus': 'ACTIVE',
                })
              : jsonResponse({}, status: 404),
        );
        final api = fakeApi(adapter);
        if (role != 'GUEST') {
          await api.session.save(
            'private-token',
            access: access(
              role,
              tenant: role == 'TENANT_ADMIN' ? 'org' : null,
              permissions: ['CREDENTIAL_VIEW'],
            ),
          );
        }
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
        await tester.pumpWidget(MaterialApp.router(routerConfig: router));
        await tester.pumpAndSettle();
        final button = find.widgetWithText(FilledButton, 'Ver diploma');
        await tester.ensureVisible(button);
        await tester.pumpAndSettle();
        if (role == 'GUEST') {
          expect(tester.widget<FilledButton>(button).onPressed, isNull);
          expect(adapter.requests.length, 1);
        } else {
          await tester.tap(button);
          await tester.pumpAndSettle();
          expect(
            find.textContaining('Este PDF no está disponible para tu cuenta.'),
            findsOneWidget,
          );
          expect(
            nativeCalls.where((c) => c.method == 'openPdfPreview'),
            isEmpty,
          );
          expect(
            adapter.requests.last.path,
            role == 'STUDENT'
                ? '/api/me/credentials/$id/document'
                : '/api/credentials/$id/document',
          );
          expect(
            adapter.requests.last.headers['Authorization'],
            'Bearer private-token',
          );
        }
      },
    );
  }
}
