import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import '../../core/api.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class InstitutionDashboardPage extends StatelessWidget {
  final AcademicApi api;
  const InstitutionDashboardPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Panel institucional',
    api: api,
    child: ResourcePanel(
      load: () async {
        await api.refreshAccess();
        if (!api.session.can('ORGANIZATION_VIEW') || api.session.onboarding) {
          return {};
        }
        return {
          ...await api.get('/api/institution/dashboard'),
          'organization': await api.get('/api/institution/status'),
        };
      },
      content: (context, data, run) => [
        Text(
          api.session.institutionName ?? 'Mi institución',
          style: Theme.of(context).textTheme.headlineSmall,
        ),
        const SizedBox(height: 12),
        const Text(
          'Gestiona tu comunidad, revisa solicitudes y emite documentos desde tu teléfono.',
        ),
        const SizedBox(height: 20),
        if (data['organization'] != null)
          InfoCard(
            title: 'Estado: ${statusLabel(data['organization']['status'])}',
            subtitle: data['organization']['reviewNote'] as String?,
          ),
        Wrap(
          spacing: 12,
          runSpacing: 12,
          children: [
            for (final metric in const {
              'linkedStudents': 'Estudiantes',
              'credentials': 'Credenciales',
              'issued': 'Emitidas',
              'drafts': 'Borradores',
            }.entries)
              if (data[metric.key] != null)
                SizedBox(
                  width: 150,
                  child: InfoCard(
                    title: '${data[metric.key]}',
                    subtitle: metric.value,
                  ),
                ),
          ],
        ),
        for (final entry in <(String, String, String, IconData)>[
          (
            'STUDENT_VIEW',
            '/students',
            'Gestionar estudiantes',
            Icons.people_outline,
          ),
          (
            'ACADEMIC_VIEW',
            '/academic',
            'Programas y matrículas',
            Icons.school_outlined,
          ),
          (
            'REQUEST_VIEW',
            '/requests',
            'Revisar solicitudes',
            Icons.assignment_outlined,
          ),
          (
            'CREDENTIAL_VIEW',
            '/credentials',
            'Diplomas y certificados',
            Icons.workspace_premium_outlined,
          ),
          (
            'ORGANIZATION_VIEW',
            '/organization',
            'Datos de mi organización',
            Icons.apartment_outlined,
          ),
          ('USER_VIEW', '/team', 'Equipo de trabajo', Icons.groups_outlined),
        ])
          if (api.session.can(entry.$1))
            Card(
              child: ListTile(
                leading: Icon(entry.$4),
                title: Text(entry.$3),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => context.go(entry.$2),
              ),
            ),
        const SizedBox(height: 16),
        const Text(
          'Las acciones disponibles dependen de tus permisos. El servidor valida la organización, la autorización del estudiante y el estado de cada documento.',
        ),
      ],
    ),
  );
}
