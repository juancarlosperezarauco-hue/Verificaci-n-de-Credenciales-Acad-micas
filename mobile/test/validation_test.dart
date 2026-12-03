import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';
import 'package:credential_wallet/features/validation/validation_page.dart';
import 'package:credential_wallet/features/validation/validation_report.dart';
import 'package:credential_wallet/shared/documents.dart';
import 'package:credential_wallet/core/navigation.dart';
import 'package:credential_wallet/core/session.dart';

import 'support/fake_api.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
          NativeDocuments.channel,
          (call) async => call.method == 'diagnostics'
              ? {
                  'manufacturer': 'TECNO',
                  'model': 'Spark',
                  'androidVersion': '13',
                  'apiLevel': 33,
                  'appVersion': '0.4.1',
                  'versionCode': '5',
                  'serial': 'private-serial',
                }
              : false,
        ),
  );
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(NativeDocuments.channel, null),
  );
  test(
    'diagnostics and reports exclude identifiers and unrecognized fields',
    () {
      final device = safeDeviceDetails({
        'model': 'Spark\n',
        'serial': 'secret',
        'email': 'owner@example.test',
        'apiLevel': 33,
        'appVersion': '0.4.1',
      });
      expect(device, {
        'model': 'Spark',
        'apiLevel': '33',
        'appVersion': '0.4.1',
      });
      final report = handsetReport(device, {
        'pdf': 'private-token',
        'selection': 'PASS',
        'unknown': 'secret',
      }, '2026-12-03');
      expect(jsonEncode(report), isNot(contains('secret')));
      expect(jsonEncode(report), isNot(contains('private-token')));
      expect(report['institutionalAcceptance'], 'NOT_RECORDED');
      expect(report['source'], 'USER_REPORTED');
      expect(
        (report['items'] as List).firstWhere((r) => r['id'] == 'pdf')['result'],
        'PENDING',
      );
    },
  );
  test('manual cases remain pending without participant observations', () {
    final report = handsetReport({}, {}, '2026-12-03', probeStatus: 400);
    expect(
      (report['items'] as List).every((r) => r['result'] == 'PENDING'),
      true,
    );
    expect(report['serviceProbe']['kind'], 'AUTOMATED_NETWORK_ONLY');
    expect(
      accessRedirect(AcademicSession(FakeStorage()), '/validation'),
      isNull,
    );
  });
  testWidgets(
    'reads installed version and detects API connectivity without a bearer or approving manual cases',
    (tester) async {
      final adapter = RoutingAdapter(
        (_) =>
            jsonResponse({'message': 'Credencial no encontrada'}, status: 400),
      );
      final api = fakeApi(adapter);
      await api.session.save('private-jwt', access: access('STUDENT'));
      final router = GoRouter(
        initialLocation: '/validation',
        routes: [
          GoRoute(
            path: '/validation',
            builder: (_, _) => ValidationPage(api: api),
          ),
        ],
      );
      await tester.pumpWidget(MaterialApp.router(routerConfig: router));
      await tester.pumpAndSettle();
      expect(find.textContaining('0.4.1'), findsOneWidget);
      expect(find.textContaining('Android: 13'), findsOneWidget);
      await tester.tap(find.text('Comprobar conexión con el servidor'));
      await tester.pumpAndSettle();
      expect(
        adapter.requests.single.headers.containsKey('Authorization'),
        false,
      );
      expect(find.textContaining('La API respondió.'), findsOneWidget);
      expect(
        find.byWidgetPredicate(
          (w) =>
              w is DropdownButtonFormField<String> &&
              w.initialValue == 'PENDING',
        ),
        findsWidgets,
      );
      await tester.pumpWidget(const SizedBox());
      router.dispose();
    },
  );
}
