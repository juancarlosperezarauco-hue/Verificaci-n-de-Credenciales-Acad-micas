import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:credential_wallet/features/requests/requests_page.dart';
import 'package:credential_wallet/features/auth/register_page.dart';

import 'support/fake_api.dart';

void main() {
  for (final changed in [false, true]) {
    for (final reviewer in ['user-1', 'another-reviewer']) {
      testWidgets(
        'approval requires another reviewer and unchanged profile ($reviewer, changed=$changed)',
        (tester) async {
          final adapter = RoutingAdapter(
            (r) => jsonResponse({
              'items': [
                {
                  'id': 'request-1',
                  'title': 'Certificado de prueba',
                  'institutionName': 'Instituto A',
                  'studentName': 'Estudiante de prueba',
                  'programName': 'Curso A',
                  'status': 'REVIEWED',
                  'reviewerId': reviewer,
                  'profileChanged': changed,
                  'events': [],
                  'attachments': [],
                },
              ],
              'total': 1,
            }),
          );
          final api = fakeApi(adapter);
          await api.session.save(
            'test',
            access: access(
              'CUSTOM',
              tenant: 'tenant-a',
              permissions: ['REQUEST_VIEW', 'REQUEST_APPROVE'],
            ),
          );
          final router = GoRouter(
            initialLocation: '/requests',
            routes: [
              GoRoute(
                path: '/requests',
                builder: (_, _) => RequestsPage(api: api),
              ),
            ],
          );
          addTearDown(router.dispose);
          await tester.pumpWidget(MaterialApp.router(routerConfig: router));
          await tester.pumpAndSettle();
          expect(
            find.text('Aprobar'),
            !changed && reviewer != 'user-1' ? findsOneWidget : findsNothing,
          );
          expect(
            adapter.requests.single.path,
            '/api/institution/credential-requests',
          );
          expect(
            adapter.requests.single.queryParameters.containsKey('tenantId'),
            isFalse,
          );
          expect(tester.takeException(), isNull);
        },
      );
    }
  }
  testWidgets(
    'institution registration uses dropdowns and does not ask for educational levels',
    (tester) async {
      await tester.pumpWidget(
        MaterialApp(
          home: RegisterPage(
            api: fakeApi(RoutingAdapter((_) => jsonResponse({}))),
            institution: true,
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Niveles educativos'), findsNothing);
      expect(
        find.widgetWithText(
          DropdownButtonFormField<String>,
          'Tipo de organización educativa',
        ),
        findsOneWidget,
      );
      expect(find.text('Inicial'), findsNothing);
      expect(tester.takeException(), isNull);
    },
  );
}
