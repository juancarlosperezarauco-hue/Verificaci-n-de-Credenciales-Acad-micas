import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../core/mfa_recovery.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class MfaRecoveryReviewPage extends StatefulWidget {
  final AcademicApi api;
  const MfaRecoveryReviewPage({super.key, required this.api});
  @override
  State<MfaRecoveryReviewPage> createState() => _ReviewsState();
}

class _ReviewsState extends State<MfaRecoveryReviewPage> {
  int page = 0;
  late final client = MfaRecoveryClient(widget.api);
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Recuperación de accesos',
    api: widget.api,
    child: ResourcePanel(
      key: ValueKey(page),
      load: () => client.cases(page),
      content: (context, data, run) => [
        const Text(
          'Se requieren dos revisores distintos con MFA y sesión verificada. Comprueba la identidad por un canal independiente. Nunca solicites el código privado, contraseña o QR del titular. Puedes habilitar tu MFA desde Seguridad y sesiones en la web.',
        ),
        Text('${data['totalElements']} solicitudes'),
        for (final row in data['content'] as List)
          Card(
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    (row['name'] ?? row['email']) as String,
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
                  Text(
                    '${row['email']} · ${row['organization'] ?? 'Administración de plataforma'}',
                  ),
                  SelectableText('Solicitud: ${row['id']}'),
                  Text(
                    '${recoveryLabels[row['status']] ?? row['status']} · ${row['approvals']} de 2 aprobaciones válidas',
                  ),
                  if (row['myDecision'] != null)
                    Text(
                      'Tu decisión: ${row['myDecision'] == 'APPROVE' ? 'aprobada' : 'rechazada'}',
                    ),
                  if (row['canReview'] == true)
                    TextButton(
                      onPressed: () => run(() async {
                        await showDialog<void>(
                          context: context,
                          barrierDismissible: false,
                          builder: (context) => _ReviewDialog(
                            client: client,
                            id: row['id'] as String,
                          ),
                        );
                      }),
                      child: const Text('Revisar identidad y decidir'),
                    ),
                ],
              ),
            ),
          ),
        if ((data['content'] as List).isEmpty)
          const Text('No hay solicitudes en esta página.'),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            TextButton(
              onPressed: page == 0 ? null : () => setState(() => page--),
              child: const Text('Anterior'),
            ),
            Text('Página ${page + 1}'),
            TextButton(
              onPressed: page + 1 >= (data['totalPages'] as int)
                  ? null
                  : () => setState(() => page++),
              child: const Text('Siguiente'),
            ),
          ],
        ),
      ],
    ),
  );
}

class _ReviewDialog extends StatefulWidget {
  final MfaRecoveryClient client;
  final String id;
  const _ReviewDialog({required this.client, required this.id});
  @override
  State<_ReviewDialog> createState() => _ReviewState();
}

class _ReviewState extends State<_ReviewDialog> {
  final password = TextEditingController();
  String? method, error;
  bool confirmed = false, busy = false;
  @override
  void dispose() {
    password.dispose();
    super.dispose();
  }

  Future<void> decide(String decision) async {
    if (busy ||
        password.text.isEmpty ||
        (decision == 'APPROVE' && (method == null || !confirmed))) {
      return;
    }
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await widget.client.review(
        widget.id,
        decision,
        method,
        confirmed,
        password.text,
      );
      if (mounted) Navigator.pop(context);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) {
        password.clear();
        setState(() => busy = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) => PopScope(
    canPop: !busy,
    child: AlertDialog(
      title: const Text('Revisar recuperación'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            DropdownButtonFormField<String>(
              isExpanded: true,
              initialValue: method,
              decoration: const InputDecoration(
                labelText: 'Método de comprobación',
              ),
              items: const [
                DropdownMenuItem(value: 'IN_PERSON', child: Text('Presencial')),
                DropdownMenuItem(
                  value: 'INSTITUTIONAL_CONTACT',
                  child: Text('Contacto institucional'),
                ),
              ],
              onChanged: busy
                  ? null
                  : (value) => setState(() => method = value),
            ),
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text(
                'Comprobé la identidad por un canal independiente.',
              ),
              value: confirmed,
              onChanged: busy
                  ? null
                  : (value) => setState(() => confirmed = value ?? false),
            ),
            TextField(
              controller: password,
              obscureText: true,
              enabled: !busy,
              maxLength: 128,
              autocorrect: false,
              enableSuggestions: false,
              decoration: const InputDecoration(
                labelText: 'Mi contraseña de superadministración',
              ),
            ),
            if (error != null)
              Text(error!, style: const TextStyle(color: Colors.red)),
            if (busy) const LinearProgressIndicator(),
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: busy ? null : () => Navigator.pop(context),
          child: const Text('Volver'),
        ),
        OutlinedButton(
          onPressed: busy ? null : () => decide('REJECT'),
          child: const Text('Rechazar'),
        ),
        FilledButton(
          onPressed: busy || !confirmed || method == null
              ? null
              : () => decide('APPROVE'),
          child: const Text('Aprobar'),
        ),
      ],
    ),
  );
}
