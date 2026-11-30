import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';
import '../../shared/documents.dart';

const credentialTypes = {
  'DIPLOMA': 'Diploma',
  'CERTIFICADO': 'Certificado',
  'TITULO': 'Título',
  'RECONOCIMIENTO': 'Reconocimiento',
  'CONSTANCIA': 'Constancia',
};

class RequestsPage extends StatefulWidget {
  final AcademicApi api;
  const RequestsPage({super.key, required this.api});
  @override
  State<RequestsPage> createState() => _RequestsState();
}

class _RequestsState extends State<RequestsPage> {
  int page = 0;
  String filter = 'ALL';
  Future<void> create() async {
    final records = await widget.api.list('/api/me/academic-records');
    final eligible = records.where((r) => r['status'] == 'COMPLETED').toList();
    if (eligible.isEmpty) {
      throw const InputError(
        'Tu institución debe registrar la finalización de un programa antes de solicitar el documento.',
      );
    }
    if (!mounted) return;
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => DataForm(
          title: 'Solicitar documento académico',
          fields: [
            FieldSpec(
              'recordId',
              'Programa finalizado',
              options: {
                for (final r in eligible)
                  r['id'] as String:
                      '${r['programName']} · ${r['institutionName']}',
              },
            ),
            const FieldSpec(
              'credentialType',
              'Tipo de documento',
              options: credentialTypes,
            ),
            const FieldSpec('title', 'Título del documento', maxLength: 220),
            const FieldSpec(
              'message',
              'Mensaje a la institución',
              required: false,
              maxLength: 2000,
              lines: 3,
            ),
          ],
          onSave: (v) async {
            await widget.api.post('/api/me/credential-requests', v);
          },
        ),
      ),
    );
  }

  Future<void> action(Json row, String action) async {
    final isStudent = widget.api.session.isStudent;
    String? reason;
    if ({'OBSERVE', 'REJECT'}.contains(action)) {
      reason = await askReason(
        context,
        action == 'OBSERVE'
            ? 'Indicar correcciones necesarias'
            : 'Motivo del rechazo',
      );
      if (reason == null) return;
      if (reason.length < 10) {
        throw const InputError('Explica el motivo con al menos 10 caracteres.');
      }
    } else {
      if (!await confirmAction(
        context,
        '${actionLabel(action)} solicitud',
        '${row['title']}\n${row['studentName']}',
      )) {
        return;
      }
    }
    await widget.api.post(
      '${isStudent ? '/api/me' : '/api/institution'}/credential-requests/${row['id']}/actions',
      {'action': action, 'reason': reason},
    );
  }

  @override
  Widget build(BuildContext context) {
    final api = widget.api, student = api.session.isStudent;
    return Workspace(
      title: student ? 'Mis solicitudes' : 'Solicitudes académicas',
      api: api,
      child: ResourcePanel(
        key: ValueKey('$page-$filter'),
        load: () async {
          if (student) {
            return {'items': await api.list('/api/me/credential-requests')};
          }
          return api.get(
            '/api/institution/credential-requests',
            query: {
              'page': page,
              'size': 20,
              if (filter != 'ALL') 'status': filter,
            },
          );
        },
        content: (context, data, run) => [
          InfoCard(
            title: student
                ? 'Solicita tus documentos'
                : 'Revisión y aprobación',
            subtitle: student
                ? 'Completa tu perfil y confirma tu correo. La institución revisará tu solicitud según el programa finalizado.'
                : 'La aprobación debe realizarla una persona distinta al revisor. Los cambios de perfil requieren una revisión actualizada.',
          ),
          if (student)
            FilledButton.icon(
              onPressed: () => run(create),
              icon: const Icon(Icons.add),
              label: const Text('Nueva solicitud'),
            ),
          const SizedBox(height: 16),
          if (!student)
            DropdownButtonFormField<String>(
              initialValue: filter,
              decoration: const InputDecoration(
                labelText: 'Estado de la solicitud',
              ),
              items: [
                for (final s in [
                  'ALL',
                  'SUBMITTED',
                  'IN_REVIEW',
                  'OBSERVED',
                  'REVIEWED',
                  'APPROVED',
                  'REJECTED',
                  'FULFILLED',
                  'WITHDRAWN',
                ])
                  DropdownMenuItem(
                    value: s,
                    child: Text(s == 'ALL' ? 'Todos' : statusLabel(s)),
                  ),
              ],
              onChanged: (v) => setState(() {
                filter = v!;
                page = 0;
              }),
            ),
          const SizedBox(height: 16),
          if ((data['items'] as List).isEmpty)
            const Text('No hay solicitudes con este filtro.'),
          for (final raw in data['items'])
            requestCard(Map<String, dynamic>.from(raw as Map), run),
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

  Widget requestCard(Json r, RunAction run) {
    final s = widget.api.session, student = s.isStudent;
    final actions = <String>[
      if (student) ...[
        if (r['status'] == 'OBSERVED') 'RESUBMIT',
        if (!{'FULFILLED', 'REJECTED', 'WITHDRAWN'}.contains(r['status']))
          'WITHDRAW',
      ] else ...[
        if (s.can('REQUEST_REVIEW')) ...[
          if (r['status'] == 'SUBMITTED') 'START',
          if (r['status'] == 'IN_REVIEW' && r['reviewerId'] == s.userId) ...[
            'OBSERVE',
            if (r['profileChanged'] != true) 'RECOMMEND',
          ],
          if ({'SUBMITTED', 'IN_REVIEW', 'REVIEWED'}.contains(r['status']))
            'REJECT',
        ],
        if (s.can('REQUEST_APPROVE') &&
            r['status'] == 'REVIEWED' &&
            r['reviewerId'] != s.userId &&
            r['profileChanged'] != true)
          'APPROVE',
      ],
    ];
    return InfoCard(
      title: r['title'] as String,
      subtitle:
          '${student ? r['institutionName'] : r['studentName']} · ${r['programName']}\n${statusLabel(r['status'])}',
      children: [
        if ((r['attachments'] as List).isNotEmpty)
          ExpansionTile(
            tilePadding: EdgeInsets.zero,
            title: const Text('Documentos adjuntos'),
            children: [
              for (final a in r['attachments'])
                ListTile(
                  title: Text(a['name'] as String),
                  leading: const Icon(Icons.attach_file),
                  onTap: () => run(
                    () => NativeDocuments.preview(
                      context,
                      widget.api,
                      '${student ? '/api/me' : '/api/institution'}/credential-requests/${r['id']}/attachments/${a['id']}',
                      a['name'] as String,
                    ),
                  ),
                  trailing:
                      student && {'SUBMITTED', 'OBSERVED'}.contains(r['status'])
                      ? IconButton(
                          tooltip: 'Eliminar adjunto',
                          icon: const Icon(Icons.delete_outline),
                          onPressed: () => run(() async {
                            if (!await confirmAction(
                              context,
                              'Eliminar adjunto',
                              '¿Quieres retirar este documento de la solicitud?',
                            )) {
                              return;
                            }
                            await widget.api.remove(
                              '/api/me/credential-requests/${r['id']}/attachments/${a['id']}',
                            );
                          }),
                        )
                      : null,
                ),
            ],
          ),
        if (student && {'SUBMITTED', 'OBSERVED'}.contains(r['status']))
          TextButton.icon(
            icon: const Icon(Icons.attach_file),
            label: const Text('Adjuntar requisito (hasta 5 MiB)'),
            onPressed: () => run(
              () => NativeDocuments.upload(
                widget.api,
                '/api/me/credential-requests/${r['id']}/attachments',
              ),
            ),
          ),
        if (r['message'] != null) Text(r['message'] as String),
        if (r['profileChanged'] == true)
          const Text(
            'El perfil cambió desde el envío. Se requiere revisión actualizada.',
            style: TextStyle(color: Colors.deepOrange),
          ),
        if ((r['events'] as List).isNotEmpty)
          ExpansionTile(
            tilePadding: EdgeInsets.zero,
            title: const Text('Historial del trámite'),
            children: [
              for (final e in r['events'])
                ListTile(
                  title: Text(statusLabel(e['status'])),
                  subtitle: Text(
                    e['reason'] as String? ??
                        actionLabel(e['action'] as String),
                  ),
                ),
            ],
          ),
        if (student && {'SUBMITTED', 'OBSERVED'}.contains(r['status']))
          TextButton(
            onPressed: () => run(() async {
              await Navigator.of(context).push<bool>(
                MaterialPageRoute(
                  builder: (_) => DataForm(
                    title: 'Corregir solicitud',
                    initial: r,
                    fields: const [
                      FieldSpec(
                        'title',
                        'Título del documento',
                        maxLength: 220,
                      ),
                      FieldSpec(
                        'message',
                        'Mensaje',
                        required: false,
                        maxLength: 2000,
                        lines: 3,
                      ),
                    ],
                    onSave: (v) => widget.api.patch(
                      '/api/me/credential-requests/${r['id']}',
                      {...v, 'templateVersionId': r['templateVersionId']},
                    ),
                  ),
                ),
              );
            }),
            child: const Text('Editar solicitud'),
          ),
        Wrap(
          spacing: 8,
          children: [
            for (final a in actions)
              OutlinedButton(
                onPressed: () => run(() => action(r, a)),
                child: Text(actionLabel(a)),
              ),
          ],
        ),
      ],
    );
  }
}

String actionLabel(String action) =>
    const {
      'START': 'Iniciar revisión',
      'OBSERVE': 'Observar',
      'RECOMMEND': 'Recomendar aprobación',
      'APPROVE': 'Aprobar',
      'REJECT': 'Rechazar',
      'RESUBMIT': 'Reenviar',
      'WITHDRAW': 'Retirar',
      'SUBMIT': 'Enviada',
      'ISSUE': 'Emitida',
    }[action] ??
    action;
