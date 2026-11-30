import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class AcademicPage extends StatefulWidget {
  final AcademicApi api;
  const AcademicPage({super.key, required this.api});
  @override
  State<AcademicPage> createState() => _AcademicState();
}

class _AcademicState extends State<AcademicPage> {
  int page = 0;
  Future<void> program({Json? item}) async {
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => DataForm(
          title: item == null ? 'Crear programa académico' : 'Editar programa',
          initial: {
            ...?item,
            'active': item?['active'] == false ? 'false' : 'true',
          },
          fields: const [
            FieldSpec('name', 'Nombre del programa'),
            FieldSpec('kind', 'Tipo: curso, carrera, taller…', maxLength: 80),
            FieldSpec('period', 'Periodo académico', maxLength: 80),
            FieldSpec(
              'requirements',
              'Requisitos',
              required: false,
              maxLength: 2000,
              lines: 3,
            ),
            FieldSpec(
              'active',
              'Estado',
              options: {'true': 'Activo', 'false': 'Inactivo'},
            ),
          ],
          onSave: (v) async {
            final body = <String, dynamic>{
              ...v,
              'active': v['active'] == 'true',
            };
            if (item == null) {
              await widget.api.post('/api/institution/academic/programs', body);
            } else {
              await widget.api.put(
                '/api/institution/academic/programs/${item['id']}',
                body,
              );
            }
          },
        ),
      ),
    );
  }

  Future<void> enroll(List<dynamic> programs) async {
    final students = await widget.api.list('/api/students');
    if (students.isEmpty ||
        programs.where((p) => p['active'] == true).isEmpty) {
      throw const InputError(
        'Necesitas un programa activo y un estudiante vinculado.',
      );
    }
    if (!mounted) return;
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => DataForm(
          title: 'Matricular estudiante',
          initial: {
            'enrolledOn': DateTime.now().toIso8601String().substring(0, 10),
          },
          fields: [
            FieldSpec(
              'studentId',
              'Estudiante',
              options: {
                for (final s in students)
                  s['id'] as String: s['fullName'] as String,
              },
            ),
            FieldSpec(
              'programId',
              'Programa',
              options: {
                for (final p in programs)
                  if (p['active'] == true)
                    p['id'] as String: p['name'] as String,
              },
            ),
            const FieldSpec(
              'registrationCode',
              'Código de matrícula',
              maxLength: 80,
            ),
            const FieldSpec(
              'enrolledOn',
              'Fecha de matrícula (AAAA-MM-DD)',
              maxLength: 10,
            ),
          ],
          onSave: (v) async {
            await widget.api.post('/api/institution/academic/records', v);
          },
        ),
      ),
    );
  }

  Future<void> update(Json record) async {
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => DataForm(
          title: 'Actualizar matrícula',
          initial: {
            ...record,
            'completedOn':
                record['completedOn'] ??
                DateTime.now().toIso8601String().substring(0, 10),
          },
          fields: const [
            FieldSpec(
              'status',
              'Estado académico',
              options: {
                'ENROLLED': 'Matriculado',
                'COMPLETED': 'Completado',
                'WITHDRAWN': 'Retirado',
              },
            ),
            FieldSpec(
              'completedOn',
              'Fecha de finalización (AAAA-MM-DD)',
              required: false,
              maxLength: 10,
            ),
            FieldSpec('result', 'Resultado', required: false, maxLength: 120),
            FieldSpec(
              'notes',
              'Observaciones',
              required: false,
              maxLength: 2000,
              lines: 3,
            ),
          ],
          onSave: (v) => widget.api.patch(
            '/api/institution/academic/records/${record['id']}',
            {
              ...v,
              'completedOn': v['status'] == 'COMPLETED'
                  ? v['completedOn']
                  : null,
            },
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Programas y matrículas',
    api: widget.api,
    child: ResourcePanel(
      key: ValueKey(page),
      load: () async => {
        'programs': await widget.api.list('/api/institution/academic/programs'),
        ...await widget.api.get(
          '/api/institution/academic/records',
          query: {'page': page, 'size': 20},
        ),
      },
      content: (context, data, run) => [
        Text(
          'Programas académicos',
          style: Theme.of(context).textTheme.headlineSmall,
        ),
        const SizedBox(height: 16),
        if (widget.api.session.can('ACADEMIC_MANAGE'))
          FilledButton.icon(
            onPressed: () => run(() => program()),
            icon: const Icon(Icons.add),
            label: const Text('Crear programa'),
          ),
        const SizedBox(height: 16),
        for (final p in data['programs'])
          InfoCard(
            title: p['name'] as String,
            subtitle:
                '${p['kind']} · ${p['period']} · ${p['active'] == true ? 'Activo' : 'Inactivo'}',
            children: [
              if (widget.api.session.can('ACADEMIC_MANAGE'))
                TextButton(
                  onPressed: () => run(
                    () => program(item: Map<String, dynamic>.from(p as Map)),
                  ),
                  child: const Text('Editar programa'),
                ),
            ],
          ),
        const Divider(),
        Text('Matrículas', style: Theme.of(context).textTheme.headlineSmall),
        const SizedBox(height: 16),
        if (widget.api.session.can('ACADEMIC_MANAGE') &&
            widget.api.session.can('STUDENT_VIEW'))
          FilledButton.icon(
            onPressed: () => run(() => enroll(data['programs'] as List)),
            icon: const Icon(Icons.person_add_alt),
            label: const Text('Matricular estudiante'),
          ),
        const SizedBox(height: 16),
        if ((data['items'] as List).isEmpty)
          const Text('Todavía no hay matrículas.'),
        for (final r in data['items'])
          InfoCard(
            title: r['studentName'] as String,
            subtitle:
                '${r['programName']} · ${r['period']}\n${r['registrationCode']} · ${statusLabel(r['status'])}',
            children: [
              if (widget.api.session.can('ACADEMIC_MANAGE'))
                OutlinedButton(
                  onPressed: () =>
                      run(() => update(Map<String, dynamic>.from(r as Map))),
                  child: const Text('Actualizar estado'),
                ),
            ],
          ),
        PageControls(
          page: page,
          total: (data['total'] as num).toInt(),
          onPage: (p) => setState(() => page = p),
        ),
      ],
    ),
  );
}
