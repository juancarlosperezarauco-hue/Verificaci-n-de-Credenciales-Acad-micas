import 'package:material_ui/material_ui.dart';

import '../../core/api.dart';
import '../../shared/resource_panel.dart';
import '../../shared/workspace.dart';

class NotificationsPage extends StatefulWidget {
  final AcademicApi api;
  const NotificationsPage({super.key, required this.api});
  @override
  State<NotificationsPage> createState() => _NotificationsState();
}

class _NotificationsState extends State<NotificationsPage> {
  int page = 0;
  bool unread = false;
  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Notificaciones',
    api: widget.api,
    child: ResourcePanel(
      key: ValueKey('$page-$unread'),
      load: () => widget.api.get(
        '/api/me/notifications',
        query: {'page': page, 'size': 20, 'unreadOnly': unread},
      ),
      content: (context, data, run) => [
        SwitchListTile(
          title: Text('Sin leer: ${data['unread']}'),
          subtitle: const Text('Mostrar solo no leídas'),
          value: unread,
          onChanged: (v) => setState(() {
            unread = v;
            page = 0;
          }),
        ),
        OutlinedButton(
          onPressed: () => run(() async {
            await widget.api.post('/api/me/notifications/read-all', {});
          }),
          child: const Text('Marcar todas como leídas'),
        ),
        const SizedBox(height: 16),
        if ((data['items'] as List).isEmpty)
          const Text('No tienes notificaciones con este filtro.'),
        for (final n in data['items'])
          InfoCard(
            title: n['title'] as String,
            subtitle: n['readAt'] == null ? 'Nueva actualización' : 'Leída',
            children: [
              if (n['readAt'] == null)
                TextButton(
                  onPressed: () => run(
                    () => widget.api.patch(
                      '/api/me/notifications/${n['id']}/read',
                      {},
                    ),
                  ),
                  child: const Text('Marcar como leída'),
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
