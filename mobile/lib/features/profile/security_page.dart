import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class StudentSecurityPage extends StatelessWidget {
  final AcademicApi api;
  const StudentSecurityPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Seguridad de mi cuenta',
    api: api,
    child: ResourcePanel(
      load: () => api.get('/api/me/security'),
      content: (context, data, run) => [
        InfoCard(
          title: data['email'] as String,
          subtitle: data['emailVerified'] == true
              ? 'Correo confirmado'
              : 'Correo pendiente de confirmación',
          children: [
            if (data['emailVerified'] != true)
              FilledButton(
                onPressed: () => run(() async {
                  await api.post('/api/me/security/email-verification', {});
                  if (context.mounted) {
                    ScaffoldMessenger.of(context).showSnackBar(
                      const SnackBar(
                        content: Text(
                          'Solicitud enviada. Revisa tu correo; la demostración usa Mailpit.',
                        ),
                      ),
                    );
                  }
                }),
                child: const Text('Enviar confirmación de correo'),
              ),
          ],
        ),
        OutlinedButton(
          onPressed: () => run(() async {
            await Navigator.of(context).push<bool>(
              MaterialPageRoute(
                builder: (_) => DataForm(
                  title: 'Cambiar contraseña',
                  fields: [
                    const FieldSpec(
                      'currentPassword',
                      'Contraseña actual',
                      secret: true,
                      maxLength: 128,
                    ),
                    FieldSpec(
                      'newPassword',
                      'Nueva contraseña',
                      secret: true,
                      maxLength: 72,
                      validator: validPassword,
                    ),
                    FieldSpec(
                      'repeatPassword',
                      'Repite la nueva contraseña',
                      secret: true,
                      maxLength: 72,
                      validator: validPassword,
                    ),
                  ],
                  onSave: (v) async {
                    if (v['newPassword'] != v['repeatPassword']) {
                      throw const InputError('Las contraseñas no coinciden.');
                    }
                    await api.post('/api/me/security/password', {
                      'currentPassword': v['currentPassword'],
                      'newPassword': v['newPassword'],
                    });
                    await api.session.clear();
                  },
                ),
              ),
            );
          }),
          child: const Text('Cambiar contraseña'),
        ),
        OutlinedButton(
          onPressed: () => run(() async {
            await Navigator.of(context).push<bool>(
              MaterialPageRoute(
                builder: (_) => DataForm(
                  title: 'Cambiar correo electrónico',
                  fields: [
                    FieldSpec(
                      'newEmail',
                      'Nuevo correo',
                      validator: validEmail,
                    ),
                    const FieldSpec(
                      'currentPassword',
                      'Contraseña actual',
                      secret: true,
                      maxLength: 128,
                    ),
                  ],
                  onSave: (v) async {
                    await api.post('/api/me/security/email-change', v);
                    if (context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                          content: Text(
                            'Confirma el cambio mediante el enlace enviado al nuevo correo.',
                          ),
                        ),
                      );
                    }
                  },
                ),
              ),
            );
          }),
          child: const Text('Cambiar correo con confirmación'),
        ),
      ],
    ),
  );
}
