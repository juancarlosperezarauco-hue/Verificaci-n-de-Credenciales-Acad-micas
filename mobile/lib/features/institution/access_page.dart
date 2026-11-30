import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/forms.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class AccessPage extends StatelessWidget {
  final AcademicApi api;
  final bool roles;
  const AccessPage({super.key, required this.api, this.roles = false});
  @override
  Widget build(BuildContext context) => Workspace(
    title: roles ? 'Roles y permisos' : 'Equipo institucional',
    api: api,
    child: ResourcePanel(
      load: () async => {
        'items': await api.list(
          roles ? '/api/access/roles' : '/api/access/users',
        ),
      },
      content: (context, data, run) => [
        InfoCard(
          title: roles
              ? 'Acceso según responsabilidades'
              : 'Tu equipo de trabajo',
          subtitle: roles
              ? 'Los roles pertenecen únicamente a tu organización. La revisión y aprobación pueden asignarse a personas diferentes.'
              : 'Crea cuentas para maestros, revisores y encargados. Los estudiantes mantienen su cuenta global independiente.',
        ),
        if (api.session.can(roles ? 'ROLE_CREATE' : 'USER_CREATE') &&
            (roles || api.session.can('ROLE_VIEW')))
          FilledButton.icon(
            icon: const Icon(Icons.add),
            label: Text(roles ? 'Crear rol' : 'Agregar integrante'),
            onPressed: () => run(() => edit(context)),
          ),
        const SizedBox(height: 20),
        for (final item in data['items'])
          InfoCard(
            title:
                (roles ? item['name'] : item['fullName'] ?? item['email'])
                    as String,
            subtitle: roles
                ? '${(item['permissions'] as List).length} permisos'
                : '${item['email']} · ${item['active'] == true ? 'Activo' : 'Desactivado'}',
            children: [
              if (roles) Text((item['permissions'] as List).join(' · ')),
              if (roles || !{'ADMIN', 'TENANT_ADMIN'}.contains(item['role']))
                Wrap(
                  spacing: 8,
                  children: [
                    if (api.session.can(
                          roles ? 'ROLE_UPDATE' : 'USER_UPDATE',
                        ) &&
                        (roles || api.session.can('ROLE_VIEW')))
                      OutlinedButton(
                        onPressed: () => run(
                          () => edit(
                            context,
                            item: Map<String, dynamic>.from(item as Map),
                          ),
                        ),
                        child: const Text('Editar'),
                      ),
                    if (roles
                        ? api.session.can('ROLE_DELETE')
                        : api.session.can('USER_DISABLE') &&
                              item['active'] == true)
                      TextButton(
                        onPressed: () => run(() async {
                          if (!await confirmAction(
                            context,
                            roles ? 'Eliminar rol' : 'Desactivar usuario',
                            roles
                                ? 'El servidor rechazará la eliminación si el rol continúa asignado.'
                                : 'El usuario dejará de poder acceder a tu organización.',
                          )) {
                            return;
                          }
                          if (roles) {
                            await api.remove('/api/access/roles/${item['id']}');
                          } else {
                            await api.patch(
                              '/api/access/users/${item['id']}/disable',
                              {},
                            );
                          }
                        }),
                        child: Text(roles ? 'Eliminar' : 'Desactivar'),
                      ),
                  ],
                ),
            ],
          ),
      ],
    ),
  );

  Future<void> edit(BuildContext context, {Json? item}) async {
    final choices = <String, String>{};
    if (roles) {
      final permissions = (await api.dio.get<List<dynamic>>(
        '/api/access/permissions',
      )).data!;
      for (final p in permissions) {
        choices[p as String] = p.replaceAll('_', ' ');
      }
    } else {
      for (final role in await api.list('/api/access/roles')) {
        choices[role['id'] as String] = role['name'] as String;
      }
    }
    if (!context.mounted) return;
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) =>
            _AccessEditor(api: api, roles: roles, choices: choices, item: item),
      ),
    );
  }
}

class _AccessEditor extends StatefulWidget {
  final AcademicApi api;
  final bool roles;
  final Map<String, String> choices;
  final Json? item;
  const _AccessEditor({
    required this.api,
    required this.roles,
    required this.choices,
    this.item,
  });
  @override
  State<_AccessEditor> createState() => _AccessEditorState();
}

class _AccessEditorState extends State<_AccessEditor> {
  final form = GlobalKey<FormState>();
  late final name = TextEditingController(
    text: widget.item?[widget.roles ? 'name' : 'fullName'] as String?,
  );
  final email = TextEditingController(), password = TextEditingController();
  late final selected =
      (widget.item?[widget.roles ? 'permissions' : 'roleIds']
                  as List<dynamic>? ??
              [])
          .cast<String>()
          .toSet();
  bool busy = false;
  String? error;
  @override
  void dispose() {
    name.dispose();
    email.dispose();
    password.dispose();
    super.dispose();
  }

  Future<void> save() async {
    if (busy || !form.currentState!.validate()) return;
    if (widget.roles && selected.length > 19) {
      setState(() => error = 'Selecciona como máximo 19 permisos por rol.');
      return;
    }
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final body = <String, dynamic>{
        widget.roles ? 'name' : 'fullName': name.text.trim(),
        widget.roles ? 'permissions' : 'roleIds': selected.toList(),
        if (!widget.roles && widget.item == null) ...{
          'email': email.text.trim(),
          'password': password.text,
        },
      };
      final path = widget.roles ? '/api/access/roles' : '/api/access/users';
      if (widget.item == null) {
        await widget.api.post(path, body);
      } else {
        await widget.api.put('$path/${widget.item!['id']}', body);
      }
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: Text(widget.roles ? 'Configurar rol' : 'Configurar integrante'),
    ),
    body: Form(
      key: form,
      child: ListView(
        padding: const EdgeInsets.all(24),
        children: [
          TextFormField(
            controller: name,
            enabled: !busy,
            maxLength: widget.roles ? 100 : 180,
            decoration: InputDecoration(
              labelText: widget.roles ? 'Nombre del rol' : 'Nombre completo',
            ),
            validator: requiredText,
          ),
          if (!widget.roles && widget.item == null) ...[
            const SizedBox(height: 16),
            TextFormField(
              controller: email,
              enabled: !busy,
              keyboardType: TextInputType.emailAddress,
              decoration: const InputDecoration(
                labelText: 'Correo electrónico',
              ),
              validator: validEmail,
            ),
            const SizedBox(height: 16),
            TextFormField(
              controller: password,
              enabled: !busy,
              obscureText: true,
              enableSuggestions: false,
              autocorrect: false,
              maxLength: 72,
              decoration: const InputDecoration(
                labelText: 'Contraseña inicial',
              ),
              validator: validPassword,
            ),
          ],
          const SizedBox(height: 20),
          Text(
            widget.roles ? 'Permisos de este rol' : 'Roles asignados',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          if (widget.choices.isEmpty)
            const Text(
              'Crea primero un rol con los permisos de este integrante.',
            ),
          for (final entry in widget.choices.entries)
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(entry.value),
              value: selected.contains(entry.key),
              onChanged: busy
                  ? null
                  : (v) => setState(() {
                      if (v == true) {
                        selected.add(entry.key);
                      } else {
                        selected.remove(entry.key);
                      }
                    }),
            ),
          if (error != null)
            Text(error!, style: const TextStyle(color: Colors.red)),
          const SizedBox(height: 20),
          FilledButton(
            onPressed: busy ? null : save,
            child: Text(busy ? 'Guardando…' : 'Guardar'),
          ),
        ],
      ),
    ),
  );
}
