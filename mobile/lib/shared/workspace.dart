import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import '../core/api.dart';
import 'forms.dart';

class Workspace extends StatelessWidget {
  final String title;
  final Widget child;
  final AcademicApi api;
  const Workspace({
    super.key,
    required this.title,
    required this.child,
    required this.api,
  });
  @override
  Widget build(BuildContext context) {
    final path = GoRouterState.of(context).uri.path;
    final session = api.session;
    final entries = <(String, String, IconData)>[
      if (!session.signedIn) ('/login', 'Iniciar sesión', Icons.login),
      if (session.signedIn && session.isStudent) ...[
        ('/history', 'Mi expediente', Icons.folder_outlined),
        ('/share', 'Compartir mis credenciales', Icons.qr_code_2),
        ('/profile', 'Mi perfil y código', Icons.badge_outlined),
        ('/consents', 'Mis instituciones', Icons.school_outlined),
        ('/requests', 'Solicitudes', Icons.assignment_outlined),
        ('/notifications', 'Notificaciones', Icons.notifications_outlined),
        ('/security', 'Seguridad de mi cuenta', Icons.lock_outline),
        ('/identity', 'Verificar mi identidad', Icons.verified_user_outlined),
      ],
      if (session.isPlatform)
        ('/platform', 'Organizaciones', Icons.apartment_outlined),
      if (session.isPlatform)
        ('/platform/mfa-recovery', 'Recuperación de accesos', Icons.lock_reset),
      if (session.isTenant) ...[
        ('/institution', 'Panel institucional', Icons.dashboard_outlined),
        if (!session.onboarding) ...[
          if (session.can('STUDENT_VIEW'))
            ('/students', 'Estudiantes', Icons.people_outline),
          if (session.can('IDENTITY_REVIEW'))
            ('/identity', 'Revisar identidad', Icons.verified_user_outlined),
          if (session.can('ACADEMIC_VIEW'))
            ('/academic', 'Programas y matrículas', Icons.school_outlined),
          if (session.can('REQUEST_VIEW'))
            ('/requests', 'Solicitudes', Icons.assignment_outlined),
          if (session.can('CREDENTIAL_VIEW'))
            ('/credentials', 'Credenciales', Icons.workspace_premium_outlined),
          if (session.can('USER_VIEW'))
            ('/team', 'Equipo', Icons.groups_outlined),
          if (session.can('ROLE_VIEW'))
            ('/roles', 'Roles y permisos', Icons.admin_panel_settings_outlined),
        ],
        if (session.can('ORGANIZATION_VIEW'))
          ('/organization', 'Mi organización', Icons.apartment_outlined),
        if (session.can('ORGANIZATION_VIEW'))
          ('/branding', 'Imagen y firma institucional', Icons.palette_outlined),
      ],
      ('/verify', 'Verificar certificado', Icons.verified_outlined),
      ('/shared-credentials', 'Verificar selección compartida', Icons.qr_code),
      ('/server', 'Servidor de la plataforma', Icons.cloud_outlined),
      ('/validation', 'Pruebas guiadas', Icons.fact_check_outlined),
    ];
    return Scaffold(
      appBar: AppBar(
        title: Text(title),
        actions: [
          if (api.session.signedIn)
            IconButton(
              tooltip: 'Cerrar sesión',
              onPressed: () async {
                if (!await confirmAction(
                  context,
                  'Cerrar sesión',
                  '¿Quieres cerrar tu cuenta en este dispositivo?',
                )) {
                  return;
                }
                if (!context.mounted) return;
                final messenger = ScaffoldMessenger.of(context);
                final confirmed = await api.logout();
                if (!confirmed) {
                  messenger.showSnackBar(
                    const SnackBar(
                      content: Text(
                        'La sesión local se cerró. Revisa tus sesiones en la web para confirmar el cierre del servidor.',
                      ),
                    ),
                  );
                }
              },
              icon: const Icon(Icons.logout),
            ),
        ],
      ),
      drawer: Drawer(
        child: SafeArea(
          child: ListView(
            children: [
              Padding(
                padding: const EdgeInsets.all(24),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const CircleAvatar(
                      radius: 25,
                      child: Icon(Icons.school_outlined),
                    ),
                    const SizedBox(height: 16),
                    Text(
                      session.institutionName ?? 'Credenciales académicas',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                    if (session.email != null)
                      Padding(
                        padding: const EdgeInsets.only(top: 8),
                        child: Text(session.email!),
                      ),
                    const SizedBox(height: 8),
                    Text(
                      session.isStudent
                          ? 'Estudiante'
                          : session.isPlatform
                          ? 'Administración de plataforma'
                          : 'Cuenta institucional',
                    ),
                  ],
                ),
              ),
              const Divider(),
              for (final entry in entries)
                ListTile(
                  selected: path == entry.$1,
                  leading: Icon(entry.$3),
                  title: Text(entry.$2),
                  onTap: () {
                    Navigator.pop(context);
                    context.go(entry.$1);
                  },
                ),
            ],
          ),
        ),
      ),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 1000),
            child: child,
          ),
        ),
      ),
    );
  }
}
