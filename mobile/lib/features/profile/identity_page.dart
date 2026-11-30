import 'package:dio/dio.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/documents.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class IdentityPage extends StatefulWidget {
  final AcademicApi api;
  const IdentityPage({super.key, required this.api});
  @override
  State<IdentityPage> createState() => _IdentityState();
}

class _IdentityState extends State<IdentityPage> {
  int page = 0;
  @override
  Widget build(BuildContext context) {
    final api = widget.api, student = api.session.isStudent;
    return Workspace(
      title: student ? 'Verificación de mi identidad' : 'Revisar identidades',
      api: api,
      child: ResourcePanel(
        key: ValueKey(page),
        load: () => api.get(
          student
              ? '/api/me/identity-verifications'
              : '/api/institution/identity-verifications',
          query: student ? null : {'page': page, 'size': 20},
        ),
        content: (context, data, run) => [
          const InfoCard(
            title: 'Identidad protegida',
            subtitle: 'Los documentos se comparten únicamente con la institución autorizada. La validación la realiza una persona encargada de esa institución.',
          ),
          if (student) ...[
            if (data['profileComplete'] != true ||
                data['emailVerified'] != true)
              const Text(
                'Completa tu perfil y confirma tu correo antes de enviar tus documentos.',
              )
            else
              FilledButton.icon(
                icon: const Icon(Icons.upload_file),
                label: const Text('Enviar CI para revisión'),
                onPressed: () => run(() async {
                  final targets = (data['institutions'] as List)
                      .map((v) => Map<String, dynamic>.from(v as Map))
                      .toList();
                  if (targets.isEmpty) {
                    throw const InputError(
                      'Primero vincúlate con una institución desde Mis instituciones.',
                    );
                  }
                  await Navigator.of(context).push<bool>(
                    MaterialPageRoute(
                      builder: (_) =>
                          _IdentityUpload(api: api, targets: targets),
                    ),
                  );
                }),
              ),
          ],
          const SizedBox(height: 20),
          for (final item in data[student ? 'submissions' : 'items'])
            InfoCard(
              title: student
                  ? item['institutionName'] as String
                  : item['profile']['fullName'] as String,
              subtitle: statusLabel(item['effectiveStatus'] ?? item['status']),
              children: [
                if (item['reason'] != null) Text(item['reason'] as String),
                if (item['profileChanged'] == true)
                  const Text('El perfil cambió desde el envío.'),
                if (item['documentsAvailable'] == true)
                  Wrap(
                    spacing: 8,
                    children: [
                      for (final part in [
                        'front',
                        'back',
                        if (item['photoPresent'] == true) 'photo',
                      ])
                        OutlinedButton(
                          onPressed: () => run(
                            () => NativeDocuments.preview(
                              context,
                              api,
                              '${student ? '/api/me' : '/api/institution'}/identity-verifications/${item['id']}/files/$part',
                              part == 'front'
                                  ? 'Frente del CI'
                                  : part == 'back'
                                  ? 'Reverso del CI'
                                  : 'Fotografía',
                            ),
                          ),
                          child: Text(
                            part == 'front'
                                ? 'Ver frente'
                                : part == 'back'
                                ? 'Ver reverso'
                                : 'Ver fotografía',
                          ),
                        ),
                    ],
                  ),
                if (student && item['sharingActive'] == true)
                  TextButton(
                    onPressed: () => run(() async {
                      if (!await confirmAction(
                        context,
                        'Retirar documentos',
                        'La institución dejará de tener acceso a esta evidencia de identidad.',
                      )) {
                        return;
                      }
                      await api.post(
                        '/api/me/identity-verifications/${item['id']}/withdraw',
                        {},
                      );
                    }),
                    child: const Text('Retirar documentos'),
                  ),
                if (!student &&
                    item['status'] == 'PENDING' &&
                    item['sharingActive'] == true &&
                    item['profileChanged'] != true)
                  Wrap(
                    spacing: 8,
                    children: [
                      FilledButton(
                        onPressed: () => run(() async {
                          if (!await confirmAction(
                            context,
                            'Verificar identidad',
                            'Confirma que revisaste los documentos y que coinciden con el perfil.',
                          )) {
                            return;
                          }
                          await api.post(
                            '/api/institution/identity-verifications/${item['id']}/decision',
                            {'status': 'VERIFIED'},
                          );
                        }),
                        child: const Text('Verificar'),
                      ),
                      OutlinedButton(
                        onPressed: () => run(() async {
                          final reason = await askReason(
                            context,
                            'Motivo del rechazo',
                          );
                          if (reason == null) return;
                          if (reason.length < 10) {
                            throw const InputError(
                              'Explica el rechazo con al menos 10 caracteres.',
                            );
                          }
                          await api.post(
                            '/api/institution/identity-verifications/${item['id']}/decision',
                            {'status': 'REJECTED', 'reason': reason},
                          );
                        }),
                        child: const Text('Rechazar'),
                      ),
                    ],
                  ),
              ],
            ),
          if (!student)
            PageControls(
              page: page,
              total: (data['total'] as num).toInt(),
              onPage: (p) => setState(() => page = p),
            ),
        ],
      ),
    );
  }
}

class _IdentityUpload extends StatefulWidget {
  final AcademicApi api;
  final List<Json> targets;
  const _IdentityUpload({required this.api, required this.targets});
  @override
  State<_IdentityUpload> createState() => _IdentityUploadState();
}

class _IdentityUploadState extends State<_IdentityUpload> {
  String? tenant, error;
  final files = <String, NativeFile>{};
  bool accepted = false, busy = false;
  Future<void> pick(String part) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      final file = await NativeDocuments.pick(images: true);
      if (file != null && mounted) setState(() => files[part] = file);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> submit() async {
    if (busy) return;
    if (tenant == null ||
        files['front'] == null ||
        files['back'] == null ||
        !accepted) {
      setState(
        () => error = 'Selecciona la institución, adjunta frente y reverso y acepta compartirlos.',
      );
      return;
    }
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await widget.api.dio.post<void>(
        '/api/me/identity-verifications',
        data: FormData.fromMap({
          'tenantId': tenant,
          'accepted': true,
          for (final entry in files.entries) entry.key: entry.value.part(),
        }),
      );
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Enviar documentos de identidad')),
    body: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        DropdownButtonFormField<String>(
          decoration: const InputDecoration(
            labelText: 'Institución que revisará tus documentos',
          ),
          isExpanded: true,
          items: [
            for (final t in widget.targets)
              DropdownMenuItem(
                value: t['id'] as String,
                child: Text(
                  t['name'] as String,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
          ],
          onChanged: busy ? null : (v) => setState(() => tenant = v),
        ),
        const SizedBox(height: 20),
        const Text(
          'JPEG o PNG, hasta 5 MiB por imagen. Evita incluir documentos de otras personas.',
        ),
        for (final part in ['front', 'back', 'photo'])
          Padding(
            padding: const EdgeInsets.only(top: 16),
            child: OutlinedButton.icon(
              onPressed: busy ? null : () => pick(part),
              icon: Icon(
                files[part] == null
                    ? Icons.upload_file
                    : Icons.check_circle_outline,
              ),
              label: Text(
                '${part == 'front'
                    ? 'Frente del CI'
                    : part == 'back'
                    ? 'Reverso del CI'
                    : 'Fotografía (opcional)'}${files[part] == null ? '' : ' · seleccionado'}',
              ),
            ),
          ),
        CheckboxListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text(
            'Autorizo a esta institución a revisar mis documentos para validar mi identidad.',
          ),
          value: accepted,
          onChanged: busy ? null : (v) => setState(() => accepted = v == true),
        ),
        if (error != null)
          Text(error!, style: const TextStyle(color: Colors.red)),
        const SizedBox(height: 20),
        FilledButton(
          onPressed: busy ? null : submit,
          child: Text(busy ? 'Enviando…' : 'Enviar para revisión'),
        ),
      ],
    ),
  );
}
