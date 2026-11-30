import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';
import '../auth/register_page.dart';

class OrganizationPage extends StatelessWidget {
  final AcademicApi api;
  const OrganizationPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Mi organización',
    api: api,
    child: ResourcePanel(
      load: () async {
        await api.refreshAccess();
        return {
          'details': await api.get('/api/institution/details'),
          'status': await api.get('/api/institution/status'),
        };
      },
      content: (context, data, run) {
        final d = data['details'] as Json, s = data['status'] as Json;
        return [
          InfoCard(
            title: d['legalName'] as String,
            subtitle:
                '${institutionTypes[d['institutionType']] ?? d['institutionType']} · ${statusLabel(s['status'])}',
            children: [
              if (s['reviewNote'] != null) Text('Revisión: ${s['reviewNote']}'),
              Text('Identificador de acceso: ${s['slug']}'),
              Text('${d['country']} · ${d['region']}'),
              Text(d['address'] as String),
              Text('${d['phone']} · ${d['contactEmail']}'),
            ],
          ),
          InfoCard(
            title: 'Representante',
            subtitle:
                '${d['representative']['fullName']}\n${d['representative']['position']}\n${d['representative']['email']}',
          ),
          if (api.session.can('ORGANIZATION_UPDATE')) ...[
            FilledButton.icon(
              icon: const Icon(Icons.edit_outlined),
              label: const Text('Editar datos institucionales'),
              onPressed: () => run(() async {
                await Navigator.of(context).push<bool>(
                  MaterialPageRoute(
                    builder: (_) => DataForm(
                      title: 'Datos de mi organización',
                      fields: organizationFields(),
                      initial: organizationValues(d),
                      onSave: (v) => api.put('/api/institution/details', {
                        ...organizationBody(v),
                        'educationLevels': d['educationLevels'] ?? [],
                      }),
                    ),
                  ),
                );
              }),
            ),
            if ({'OBSERVED', 'REJECTED'}.contains(s['status']))
              OutlinedButton(
                onPressed: () => run(() async {
                  if (!await confirmAction(
                    context,
                    'Solicitar revisión',
                    'Se enviarán los datos corregidos a la administración de la plataforma.',
                  )) {
                    return;
                  }
                  await api.post('/api/institution/submit-review', {});
                }),
                child: const Text('Enviar nuevamente a revisión'),
              ),
          ],
          if (api.session.onboarding)
            const Padding(
              padding: EdgeInsets.only(top: 24),
              child: Text(
                'Tu organización debe ser aprobada para gestionar estudiantes y emitir credenciales. Puedes completar sus datos mientras está en revisión. Desliza para actualizar su estado.',
              ),
            ),
        ];
      },
    ),
  );
}
