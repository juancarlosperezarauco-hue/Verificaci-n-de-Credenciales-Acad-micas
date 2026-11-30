import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class InstitutionStudentsPage extends StatefulWidget {
  final AcademicApi api;
  const InstitutionStudentsPage({super.key, required this.api});
  @override
  State<InstitutionStudentsPage> createState() => _StudentsState();
}

class _StudentsState extends State<InstitutionStudentsPage> {
  String query = '';
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Estudiantes de mi institución',
    api: widget.api,
    child: ResourcePanel(
      load: () async => {'items': await widget.api.list('/api/students')},
      content: (context, data, run) => [
        const InfoCard(
          title: 'Una identidad, varias instituciones',
          subtitle: 'El estudiante crea su propia cuenta. Vincúlalo con el código EST de su perfil o con su autorización de un solo uso.',
        ),
        if (widget.api.session.can('STUDENT_LINK'))
          FilledButton.icon(
            icon: const Icon(Icons.person_add_alt),
            label: const Text('Vincular estudiante por código'),
            onPressed: () => run(() async {
              await Navigator.of(context).push<bool>(
                MaterialPageRoute(
                  builder: (_) => DataForm(
                    title: 'Vincular estudiante',
                    fields: const [
                      FieldSpec(
                        'code',
                        'Código entregado por el estudiante',
                        maxLength: 80,
                      ),
                    ],
                    onSave: (v) async {
                      await widget.api.post('/api/students/redeem', v);
                    },
                  ),
                ),
              );
            }),
          ),
        const SizedBox(height: 20),
        TextField(
          decoration: const InputDecoration(
            labelText: 'Buscar por nombre o documento',
            prefixIcon: Icon(Icons.search),
          ),
          onChanged: (v) => setState(() => query = v.trim().toLowerCase()),
        ),
        const SizedBox(height: 20),
        Text('${(data['items'] as List).length} estudiantes vinculados'),
        const SizedBox(height: 12),
        for (final item in data['items'])
          if ('${item['fullName']} ${item['documentNumber']}'
              .toLowerCase()
              .contains(query))
            InfoCard(
              title: item['fullName'] as String,
              subtitle:
                  '${item['documentType']}: ${item['documentNumber']} · ${item['country']}',
            ),
      ],
    ),
  );
}
