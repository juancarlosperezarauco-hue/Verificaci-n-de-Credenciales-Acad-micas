import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import '../core/api.dart';

String? requiredText(String? value) =>
    value == null || value.trim().isEmpty ? 'Completa este campo.' : null;
String? validEmail(String? value) =>
    value != null &&
        RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(value.trim())
    ? null
    : 'Escribe un correo válido.';
String? validPassword(String? value) =>
    value != null && value.length >= 10 && value.length <= 72
    ? null
    : 'Usa entre 10 y 72 caracteres.';

class FieldSpec {
  final String key, label;
  final bool required, secret, date;
  final int maxLength, lines;
  final Map<String, String>? options;
  final String? Function(String?)? validator;
  const FieldSpec(
    this.key,
    this.label, {
    this.required = true,
    this.secret = false,
    this.date = false,
    this.maxLength = 180,
    this.lines = 1,
    this.options,
    this.validator,
  });
}

/// A bounded form shared by native feature screens, with explicit API field names.
class DataForm extends StatefulWidget {
  final String title, submitLabel;
  final List<FieldSpec> fields;
  final Map<String, dynamic> initial;
  final Future<void> Function(Map<String, String>) onSave;
  final bool closeOnSave;
  const DataForm({
    super.key,
    required this.title,
    required this.fields,
    required this.onSave,
    this.initial = const {},
    this.submitLabel = 'Guardar',
    this.closeOnSave = true,
  });
  @override
  State<DataForm> createState() => _DataFormState();
}

class _DataFormState extends State<DataForm> {
  final form = GlobalKey<FormState>();
  late final controllers = {
    for (final f in widget.fields)
      f.key: TextEditingController(
        text: widget.initial[f.key]?.toString() ?? '',
      ),
  };
  bool busy = false;
  String? error;
  @override
  void dispose() {
    for (final c in controllers.values) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> save() async {
    if (busy || !form.currentState!.validate()) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await widget.onSave({
        for (final f in widget.fields)
          f.key: f.secret
              ? controllers[f.key]!.text
              : controllers[f.key]!.text.trim(),
      });
      if (mounted && widget.closeOnSave) Navigator.of(context).pop(true);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: Text(widget.title),
      leading: Navigator.of(context).canPop()
          ? null
          : IconButton(
              tooltip: 'Volver',
              icon: const Icon(Icons.arrow_back),
              onPressed: busy ? null : () => context.go('/login'),
            ),
    ),
    body: Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 680),
        child: Form(
          key: form,
          child: ListView(
            padding: const EdgeInsets.all(24),
            children: [
              for (final f in widget.fields)
                Padding(
                  padding: const EdgeInsets.only(bottom: 18),
                  child: f.options != null
                      ? DropdownButtonFormField<String>(
                          initialValue:
                              f.options!.containsKey(controllers[f.key]!.text)
                              ? controllers[f.key]!.text
                              : null,
                          isExpanded: true,
                          decoration: InputDecoration(labelText: f.label),
                          items: [
                            for (final entry in f.options!.entries)
                              DropdownMenuItem(
                                value: entry.key,
                                child: Text(
                                  entry.value,
                                  overflow: TextOverflow.ellipsis,
                                ),
                              ),
                          ],
                          onChanged: busy
                              ? null
                              : (value) =>
                                    controllers[f.key]!.text = value ?? '',
                          validator:
                              f.validator ?? (f.required ? requiredText : null),
                        )
                      : TextFormField(
                          controller: controllers[f.key],
                          enabled: !busy,
                          readOnly: f.date,
                          onTap: !f.date
                              ? null
                              : () async {
                                  final now = DateTime.now();
                                  final selected = await showDatePicker(
                                    context: context,
                                    initialDate:
                                        DateTime.tryParse(
                                          controllers[f.key]!.text,
                                        ) ??
                                        DateTime(now.year - 18),
                                    firstDate: DateTime(1900),
                                    lastDate: now,
                                  );
                                  if (selected != null) {
                                    controllers[f.key]!.text = selected
                                        .toIso8601String()
                                        .substring(0, 10);
                                  }
                                },
                          obscureText: f.secret,
                          maxLength: f.maxLength,
                          maxLines: f.secret ? 1 : f.lines,
                          autocorrect: !f.secret,
                          enableSuggestions: !f.secret,
                          keyboardType: f.key.toLowerCase().contains('email')
                              ? TextInputType.emailAddress
                              : null,
                          decoration: InputDecoration(
                            labelText: f.label,
                            counterText: '',
                          ),
                          validator:
                              f.validator ?? (f.required ? requiredText : null),
                        ),
                ),
              if (error != null)
                Padding(
                  padding: const EdgeInsets.only(bottom: 16),
                  child: Text(
                    error!,
                    style: const TextStyle(color: Colors.red),
                  ),
                ),
              FilledButton(
                onPressed: busy ? null : save,
                child: Text(busy ? 'Guardando…' : widget.submitLabel),
              ),
            ],
          ),
        ),
      ),
    ),
  );
}

Future<bool> confirmAction(
  BuildContext context,
  String title,
  String description,
) async =>
    await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Text(description),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancelar'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Confirmar'),
          ),
        ],
      ),
    ) ??
    false;

Future<String?> askReason(BuildContext context, String title) async {
  String? reason;
  await Navigator.of(context).push<bool>(
    MaterialPageRoute(
      builder: (_) => DataForm(
        title: title,
        fields: const [FieldSpec('reason', 'Motivo', maxLength: 500, lines: 3)],
        onSave: (values) async {
          reason = values['reason'];
        },
      ),
    ),
  );
  return reason;
}
