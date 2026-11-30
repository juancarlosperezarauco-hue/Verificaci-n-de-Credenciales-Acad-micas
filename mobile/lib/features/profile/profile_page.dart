import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../core/api.dart';
import '../../shared/workspace.dart';
import '../../shared/forms.dart';
import '../auth/register_page.dart';
import '../../shared/documents.dart';

class ProfilePage extends StatefulWidget {
  final AcademicApi api;
  const ProfilePage({super.key, required this.api});
  @override
  State<ProfilePage> createState() => _ProfileState();
}

class _ProfileState extends State<ProfilePage> {
  Map<String, dynamic>? profile;
  String? error;
  bool loading = false;
  Future<void> edit() async {
    final saved = await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => DataForm(
          title: 'Completar mi perfil',
          initial: profile ?? {},
          fields: [
            const FieldSpec('fullName', 'Nombre completo'),
            const FieldSpec(
              'documentType',
              'Tipo de documento',
              options: documentTypes,
            ),
            const FieldSpec(
              'documentNumber',
              'Número de documento',
              maxLength: 80,
            ),
            FieldSpec(
              'dateOfBirth',
              'Fecha de nacimiento (AAAA-MM-DD)',
              date: true,
              maxLength: 10,
              validator: (v) {
                final date = DateTime.tryParse(v ?? '');
                return date != null &&
                        date.isBefore(DateTime.now()) &&
                        date.toIso8601String().substring(0, 10) == v
                    ? null
                    : 'Escribe una fecha de nacimiento válida: AAAA-MM-DD.';
              },
            ),
            const FieldSpec('country', 'País', options: countries),
            const FieldSpec(
              'department',
              'Departamento o región',
              maxLength: 120,
            ),
          ],
          onSave: (v) => widget.api.patch('/api/me/profile', v),
        ),
      ),
    );
    if (saved == true && mounted) await load();
  }

  @override
  void initState() {
    super.initState();
    load();
  }

  Future<void> load() async {
    if (loading) return;
    setState(() {
      loading = true;
      error = null;
    });
    try {
      final value = await widget.api.profile();
      if (mounted) setState(() => profile = value);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => loading = false);
    }
  }

  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Mi perfil y código',
    api: widget.api,
    child: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        if (loading) const Center(child: CircularProgressIndicator()),
        if (error != null)
          Text(error!, style: const TextStyle(color: Colors.red)),
        if (profile != null) ...[
          Text(
            profile!['fullName'] as String? ?? 'Mi identidad académica',
            style: Theme.of(context).textTheme.headlineSmall,
          ),
          const SizedBox(height: 16),
          Wrap(
            spacing: 8,
            children: [
              OutlinedButton.icon(
                icon: const Icon(Icons.add_a_photo_outlined),
                label: const Text('Subir fotografía'),
                onPressed: loading
                    ? null
                    : () async {
                        final messenger = ScaffoldMessenger.of(context);
                        try {
                          await NativeDocuments.upload(
                            widget.api,
                            '/api/me/avatar',
                            images: true,
                          );
                          if (mounted) {
                            messenger.showSnackBar(
                              const SnackBar(
                                content: Text('Fotografía actualizada.'),
                              ),
                            );
                          }
                        } catch (e) {
                          if (mounted) setState(() => error = apiError(e));
                        }
                      },
              ),
              TextButton(
                onPressed: loading
                    ? null
                    : () async {
                        try {
                          await NativeDocuments.preview(
                            context,
                            widget.api,
                            '/api/me/avatar',
                            'Mi fotografía',
                          );
                        } catch (e) {
                          if (mounted) setState(() => error = apiError(e));
                        }
                      },
                child: const Text('Ver fotografía'),
              ),
            ],
          ),
          Text(
            '${profile!['documentType'] ?? 'Documento'}: ${profile!['documentNumber'] ?? 'Sin completar'}',
          ),
          Text('Nacimiento: ${profile!['dateOfBirth'] ?? 'Sin completar'}'),
          Text(
            '${profile!['country'] ?? ''} · ${profile!['department'] ?? ''}',
          ),
          const SizedBox(height: 16),
          FilledButton.icon(
            onPressed: loading ? null : edit,
            icon: const Icon(Icons.edit_outlined),
            label: Text(
              profile!['profileComplete'] == true
                  ? 'Editar mi perfil'
                  : 'Completar mi perfil',
            ),
          ),
          const SizedBox(height: 16),
          if (profile!['profileComplete'] != true)
            const Text(
              'Completa tus datos para obtener tu código y compartirlo con una institución.',
            )
          else ...[
            const Text(
              'Comparte este código únicamente con las instituciones que quieras autorizar. No muestra tu historial de otras organizaciones.',
            ),
            const SizedBox(height: 24),
            Center(
              child: QrImageView(
                data: profile!['searchCode'] as String,
                size: 240,
                backgroundColor: Colors.white,
                semanticsLabel: 'Código QR de búsqueda del estudiante',
              ),
            ),
            const SizedBox(height: 20),
            SelectableText(
              profile!['searchCode'] as String,
              textAlign: TextAlign.center,
              style: const TextStyle(fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 20),
            FilledButton.icon(
              onPressed: () async {
                final messenger = ScaffoldMessenger.of(context);
                await Clipboard.setData(
                  ClipboardData(text: profile!['searchCode'] as String),
                );
                if (mounted) {
                  messenger.showSnackBar(
                    const SnackBar(content: Text('Código copiado.')),
                  );
                }
              },
              icon: const Icon(Icons.copy),
              label: const Text('Copiar código'),
            ),
            const SizedBox(height: 20),
            OutlinedButton(
              onPressed: () async {
                if (!await confirmAction(
                  context,
                  'Cambiar mi código',
                  'El código anterior dejará de permitir nuevas vinculaciones. Los documentos ya emitidos permanecen en tu expediente.',
                )) {
                  return;
                }
                try {
                  await widget.api.post('/api/me/search-code/rotate', {});
                  if (mounted) await load();
                } catch (e) {
                  if (mounted) setState(() => error = apiError(e));
                }
              },
              child: const Text('Generar un código nuevo'),
            ),
          ],
        ],
        const SizedBox(height: 24),
        OutlinedButton(
          onPressed: loading ? null : load,
          child: const Text('Actualizar'),
        ),
      ],
    ),
  );
}
