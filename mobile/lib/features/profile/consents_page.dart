import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class ConsentsPage extends StatelessWidget {
  final AcademicApi api;
  const ConsentsPage({super.key, required this.api});
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Mis instituciones',
    api: api,
    child: ResourcePanel(
      load: () async => {'items': await api.list('/api/me/consents')},
      content: (context, data, run) => [
        const InfoCard(
          title: 'Tú decides con quién compartir',
          subtitle: 'Comparte tu código de perfil o crea una autorización de un solo uso dirigida a una institución. Retirarla no elimina tus certificados anteriores.',
        ),
        FilledButton.icon(
          icon: const Icon(Icons.add),
          label: const Text('Autorizar institución'),
          onPressed: () => run(() async {
            Json? generated;
            await Navigator.of(context).push<bool>(
              MaterialPageRoute(
                builder: (_) => DataForm(
                  title: 'Autorizar institución',
                  fields: const [
                    FieldSpec(
                      'institutionSlug',
                      'Identificador de acceso de la institución',
                      maxLength: 80,
                    ),
                  ],
                  onSave: (v) async {
                    generated = await api.post('/api/me/consents', v);
                  },
                ),
              ),
            );
            if (generated == null || !context.mounted) return;
            await showDialog<void>(
              context: context,
              builder: (context) => AlertDialog(
                title: const Text('Código de autorización'),
                content: SelectableText(
                  '${generated!['code']}\n\nCompártelo solamente con esa institución. Se muestra una sola vez y tiene vencimiento.',
                ),
                actions: [
                  TextButton(
                    onPressed: () => Clipboard.setData(
                      ClipboardData(text: generated!['code'] as String),
                    ),
                    child: const Text('Copiar'),
                  ),
                  TextButton(
                    onPressed: () => Navigator.pop(context),
                    child: const Text('Cerrar'),
                  ),
                ],
              ),
            );
          }),
        ),
        const SizedBox(height: 20),
        if ((data['items'] as List).isEmpty)
          const Text('Todavía no autorizaste instituciones.'),
        for (final item in data['items'])
          InfoCard(
            title: item['institutionName'] as String,
            subtitle:
                '${item['institutionSlug']} · ${item['revokedAt'] != null
                    ? 'Autorización retirada'
                    : item['usedAt'] != null
                    ? 'Vinculado'
                    : 'Pendiente de uso'}',
            children: [
              if (item['revokedAt'] == null)
                OutlinedButton(
                  onPressed: () => run(() async {
                    if (!await confirmAction(
                      context,
                      'Retirar autorización',
                      'Esta institución dejará de tener acceso a tu perfil mediante esta autorización.',
                    )) {
                      return;
                    }
                    await api.remove('/api/me/consents/${item['id']}');
                  }),
                  child: const Text('Retirar autorización'),
                ),
            ],
          ),
      ],
    ),
  );
}
