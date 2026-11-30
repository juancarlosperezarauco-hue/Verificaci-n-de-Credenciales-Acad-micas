import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';

class RecoverPage extends StatelessWidget {
  final AcademicApi api;
  const RecoverPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => DataForm(
    title: 'Recuperar cuenta de estudiante',
    submitLabel: 'Solicitar recuperación',
    closeOnSave: false,
    fields: [FieldSpec('email', 'Correo electrónico', validator: validEmail)],
    onSave: (v) async {
      await api.post('/api/auth/student/password-reset/request', {
        'email': v['email'],
      });
      if (context.mounted) {
        await showDialog<void>(
          context: context,
          builder: (context) => AlertDialog(
            title: const Text('Revisa tu correo'),
            content: const Text(
              'Si existe una cuenta con ese correo, recibirás un enlace para restablecer la contraseña. En la demostración, los mensajes se consultan en Mailpit.',
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(context),
                child: const Text('Entendido'),
              ),
            ],
          ),
        );
      }
    },
  );
}
