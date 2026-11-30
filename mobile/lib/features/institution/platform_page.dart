import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class PlatformPage extends StatelessWidget {
  final AcademicApi api;
  const PlatformPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Organizaciones de la plataforma',
    api: api,
    child: ResourcePanel(
      load: () async => {
        'items': await api.list('/api/platform/organizations'),
      },
      content: (context, data, run) => [
        const InfoCard(
          title: 'Administración global',
          subtitle: 'Aprueba el registro de organizaciones y supervisa su estado. Cada institución conserva sus propios usuarios y expedientes.',
        ),
        if ((data['items'] as List).isEmpty)
          const Text('Todavía no se registraron organizaciones.'),
        for (final org in data['items'])
          InfoCard(
            title: org['name'] as String,
            subtitle: '${org['slug']} · ${statusLabel(org['status'])}',
            children: [
              if (org['reviewNote'] != null) Text(org['reviewNote'] as String),
              TextButton(
                onPressed: () => run(() async {
                  final details = await api.get(
                    '/api/platform/organizations/${org['id']}/details',
                  );
                  if (!context.mounted) return;
                  await showDialog<void>(
                    context: context,
                    builder: (context) => AlertDialog(
                      title: Text(org['name'] as String),
                      content: SingleChildScrollView(
                        child: Text(
                          '${details['country']} · ${details['region']}\n${details['address']}\n${details['contactEmail']}\nNIT/RUC: ${details['taxId'] ?? 'No registrado'}\nLicencia: ${details['educationLicense'] ?? 'No registrada'}\nRepresentante: ${details['representative']['fullName']}\n${details['representative']['email']}',
                        ),
                      ),
                      actions: [
                        TextButton(
                          onPressed: () => Navigator.pop(context),
                          child: const Text('Cerrar'),
                        ),
                      ],
                    ),
                  );
                }),
                child: const Text('Consultar datos'),
              ),
              Wrap(
                spacing: 8,
                children: [
                  for (final status in org['allowedTransitions'] ?? [])
                    OutlinedButton(
                      onPressed: () => run(() async {
                        final reason = await askReason(
                          context,
                          '${statusLabel(status)}: ${org['name']}',
                        );
                        if (reason == null || !context.mounted) return;
                        if (!await confirmAction(
                          context,
                          'Confirmar cambio de estado',
                          'Cambiarás esta organización a ${statusLabel(status)}. El cambio afecta a sus usuarios.',
                        )) {
                          return;
                        }
                        await api.patch(
                          '/api/platform/organizations/${org['id']}/status',
                          {'status': status, 'reason': reason},
                        );
                      }),
                      child: Text(statusLabel(status)),
                    ),
                ],
              ),
            ],
          ),
      ],
    ),
  );
}
