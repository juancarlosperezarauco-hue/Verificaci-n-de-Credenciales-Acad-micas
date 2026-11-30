import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';

class ServerPage extends StatelessWidget {
  final AcademicApi api;
  final Future<void> Function(String) onChange;
  const ServerPage({super.key, required this.api, required this.onChange});
  @override
  Widget build(BuildContext context) => DataForm(
    title: 'Servidor de la plataforma',
    initial: {'server': api.server},
    closeOnSave: false,
    submitLabel: 'Guardar servidor',
    fields: [
      FieldSpec(
        'server',
        'Dirección HTTPS de tu plataforma',
        maxLength: 255,
        validator: (v) {
          try {
            validateApiUrl(v?.trim() ?? '');
            return null;
          } catch (_) {
            return 'Usa una dirección HTTPS sin rutas, claves ni parámetros.';
          }
        },
      ),
    ],
    onSave: (v) async {
      final next = validateApiUrl(v['server']!).origin;
      if (next == api.server) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Este servidor ya está configurado.')),
        );
        return;
      }
      if (!await confirmAction(
        context,
        'Cambiar servidor',
        'Se cerrará tu sesión actual. Ingresa únicamente la dirección de tu plataforma de confianza. Tus próximos accesos se enviarán a:\n$next',
      )) {
        return;
      }
      await api.logout();
      // Do not switch origins if secure storage could retain the previous token.
      await api.session.clear();
      await onChange(next);
    },
  );
}
