import 'package:dio/dio.dart';
import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import '../../core/api.dart';
import '../../shared/documents.dart';
import '../../shared/pdf_preview.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class InstitutionCredentialsPage extends StatefulWidget {
  final AcademicApi api;
  const InstitutionCredentialsPage({super.key, required this.api});
  @override
  State<InstitutionCredentialsPage> createState() => _CredentialsState();
}

class _CredentialsState extends State<InstitutionCredentialsPage> {
  String filter = 'ALL';
  Future<void> create() async {
    final students = await widget.api.list('/api/students');
    if (students.isEmpty) {
      throw const InputError(
        'Vincula primero un estudiante mediante su código.',
      );
    }
    if (!mounted) return;
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => DataForm(
          title: 'Crear credencial',
          fields: [
            FieldSpec(
              'studentId',
              'Estudiante',
              options: {
                for (final s in students)
                  s['id'] as String: s['fullName'] as String,
              },
            ),
            const FieldSpec(
              'credentialType',
              'Tipo de documento',
              options: {
                'DIPLOMA': 'Diploma',
                'CERTIFICADO': 'Certificado',
                'TITULO': 'Título',
              },
            ),
            const FieldSpec(
              'title',
              'Nombre del diploma o certificado',
              maxLength: 220,
            ),
          ],
          onSave: (v) async {
            await widget.api.post('/api/credentials', v);
          },
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final api = widget.api;
    return Workspace(
      title: 'Credenciales de mi institución',
      api: api,
      child: ResourcePanel(
        load: () async => {'items': await api.list('/api/credentials')},
        content: (context, data, run) => [
          const InfoCard(
            title: 'Diplomas y certificados',
            subtitle: 'Crea el borrador, genera el PDF, firma y emite. Los trámites académicos conservan su revisión y aprobación independiente.',
          ),
          if (api.session.can('CREDENTIAL_CREATE') &&
              api.session.can('STUDENT_VIEW'))
            FilledButton.icon(
              icon: const Icon(Icons.add),
              label: const Text('Nueva credencial'),
              onPressed: () => run(create),
            ),
          const SizedBox(height: 16),
          DropdownButtonFormField<String>(
            initialValue: filter,
            decoration: const InputDecoration(labelText: 'Estado'),
            items: [
              for (final s in ['ALL', 'DRAFT', 'ISSUED', 'REVOKED'])
                DropdownMenuItem(
                  value: s,
                  child: Text(s == 'ALL' ? 'Todos' : statusLabel(s)),
                ),
            ],
            onChanged: (v) => setState(() => filter = v!),
          ),
          const SizedBox(height: 20),
          if ((data['items'] as List).isEmpty)
            const Text('Todavía no hay credenciales.'),
          for (final c in data['items'])
            if (filter == 'ALL' || c['status'] == filter)
              InfoCard(
                title: c['title'] as String,
                subtitle:
                    '${c['holderName']} · ${c['credentialType']} · ${statusLabel(c['status'])}',
                children: [
                  if (c['testSignature'] == true)
                    const Text(
                      'Firmada con certificado de prueba.',
                      style: TextStyle(color: Colors.deepOrange),
                    ),
                  if (c['sourceRequestId'] != null)
                    const Text('Origen: solicitud académica aprobada.'),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      if (c['verificationCode'] != null &&
                          c['status'] != 'DRAFT')
                        OutlinedButton(
                          onPressed: () => context.push(
                            '/verify',
                            extra: c['verificationCode'],
                          ),
                          child: const Text('Verificar'),
                        ),
                      if (c['documentName'] != null)
                        OutlinedButton.icon(
                          icon: const Icon(Icons.picture_as_pdf_outlined),
                          label: const Text('Ver diploma'),
                          onPressed: () => run(
                            () => PdfPreviewPage.show(
                              context,
                              api,
                              c['documentName'] as String,
                              () => api.document(
                                c['id'] as String,
                                institution: true,
                              ),
                            ),
                          ),
                        ),
                      if (c['documentName'] != null)
                        OutlinedButton.icon(
                          icon: const Icon(Icons.download_outlined),
                          label: const Text('Guardar PDF'),
                          onPressed: () => run(() async {
                            final saved = await NativeDocuments.save(
                              api,
                              c['id'] as String,
                              c['verificationCode'] as String? ??
                                  c['id'] as String,
                              institution: true,
                            );
                            if (context.mounted && saved) {
                              ScaffoldMessenger.of(context).showSnackBar(
                                const SnackBar(content: Text('PDF guardado.')),
                              );
                            }
                          }),
                        ),
                      if (c['status'] == 'DRAFT') ...[
                        if (api.session.can('CREDENTIAL_CREATE') &&
                            c['signedAt'] == null)
                          OutlinedButton(
                            onPressed: () => run(() async {
                              if (c['documentName'] != null &&
                                  !await confirmAction(
                                    context,
                                    'Regenerar PDF',
                                    'Se reemplazará el PDF del borrador por un documento generado con los datos actuales.',
                                  )) {
                                return;
                              }
                              await api.post(
                                '/api/credentials/${c['id']}/generate-document',
                                {},
                              );
                            }),
                            child: Text(
                              c['documentName'] == null
                                  ? 'Generar PDF'
                                  : 'Regenerar PDF',
                            ),
                          ),
                        if (api.session.can('CREDENTIAL_SIGN') &&
                            c['documentName'] != null &&
                            c['signedAt'] == null)
                          OutlinedButton(
                            onPressed: () => run(() async {
                              if (!await confirmAction(
                                context,
                                'Firmar documento',
                                'Se aplicará el certificado configurado para esta institución.',
                              )) {
                                return;
                              }
                              await api.post(
                                '/api/credentials/${c['id']}/sign',
                                {},
                              );
                            }),
                            child: const Text('Firmar'),
                          ),
                        if (api.session.can('CREDENTIAL_ISSUE') &&
                            c['documentName'] != null)
                          FilledButton(
                            onPressed: () => run(() async {
                              if (!await confirmAction(
                                context,
                                'Emitir credencial',
                                'La credencial quedará disponible para el estudiante y su código podrá verificarse públicamente.',
                              )) {
                                return;
                              }
                              await api.dio.patch<void>(
                                '/api/credentials/${c['id']}/issue',
                                data: {},
                                options: Options(
                                  headers: {
                                    'Idempotency-Key': 'mobile-${c['id']}',
                                  },
                                ),
                              );
                            }),
                            child: const Text('Emitir'),
                          ),
                      ],
                      if (c['status'] == 'ISSUED' &&
                          api.session.can('CREDENTIAL_REVOKE'))
                        OutlinedButton(
                          onPressed: () => run(() async {
                            final reason = await askReason(
                              context,
                              'Motivo de revocación',
                            );
                            if (reason == null || !context.mounted) return;
                            if (!await confirmAction(
                              context,
                              'Revocar credencial',
                              'El documento quedará identificado como revocado en las consultas públicas.',
                            )) {
                              return;
                            }
                            await api.patch(
                              '/api/credentials/${c['id']}/revoke',
                              {'reason': reason},
                            );
                          }),
                          child: const Text('Revocar'),
                        ),
                    ],
                  ),
                ],
              ),
        ],
      ),
    );
  }
}
