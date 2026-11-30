import 'package:material_ui/material_ui.dart';

import '../core/api.dart';

typedef Json = Map<String, dynamic>;
typedef RunAction = Future<void> Function(Future<void> Function() action);

class ResourcePanel extends StatefulWidget {
  final Future<Json> Function() load;
  final List<Widget> Function(BuildContext, Json, RunAction) content;
  const ResourcePanel({super.key, required this.load, required this.content});
  @override
  State<ResourcePanel> createState() => _ResourcePanelState();
}

class _ResourcePanelState extends State<ResourcePanel> {
  Json? data;
  String? error;
  bool loading = true, busy = false;
  int generation = 0;
  @override
  void initState() {
    super.initState();
    reload();
  }

  Future<void> reload() async {
    final mine = ++generation;
    setState(() {
      loading = true;
      error = null;
    });
    try {
      final value = await widget.load();
      if (mounted && mine == generation) setState(() => data = value);
    } catch (e) {
      if (mounted && mine == generation) setState(() => error = apiError(e));
    } finally {
      if (mounted && mine == generation) setState(() => loading = false);
    }
  }

  Future<void> run(Future<void> Function() action) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      await action();
      if (mounted) await reload();
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(apiError(e))));
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Column(
    children: [
      if (busy) const LinearProgressIndicator(),
      Expanded(
        child: AbsorbPointer(
          absorbing: busy,
          child: RefreshIndicator(
            onRefresh: reload,
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.all(20),
              children: [
                if (loading)
                  const Padding(
                    padding: EdgeInsets.all(24),
                    child: Center(child: CircularProgressIndicator()),
                  )
                else if (error != null) ...[
                  const Icon(Icons.cloud_off_outlined, size: 48),
                  const SizedBox(height: 16),
                  Text(error!),
                  const SizedBox(height: 16),
                  OutlinedButton(
                    onPressed: reload,
                    child: const Text('Volver a intentar'),
                  ),
                ] else if (data != null)
                  ...widget.content(context, data!, run),
              ],
            ),
          ),
        ),
      ),
    ],
  );
}

class InfoCard extends StatelessWidget {
  final String title;
  final String? subtitle;
  final List<Widget> children;
  const InfoCard({
    super.key,
    required this.title,
    this.subtitle,
    this.children = const [],
  });
  @override
  Widget build(BuildContext context) => Card(
    margin: const EdgeInsets.only(bottom: 16),
    child: Padding(
      padding: const EdgeInsets.all(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(title, style: Theme.of(context).textTheme.titleMedium),
          if (subtitle != null)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text(subtitle!),
            ),
          if (children.isNotEmpty) const SizedBox(height: 12),
          ...children,
        ],
      ),
    ),
  );
}

class PageControls extends StatelessWidget {
  final int page, total, size;
  final void Function(int) onPage;
  const PageControls({
    super.key,
    required this.page,
    required this.total,
    required this.onPage,
    this.size = 20,
  });
  @override
  Widget build(BuildContext context) => Row(
    mainAxisAlignment: MainAxisAlignment.spaceBetween,
    children: [
      TextButton(
        onPressed: page > 0 ? () => onPage(page - 1) : null,
        child: const Text('Anterior'),
      ),
      Text('${page + 1} / ${((total + size - 1) ~/ size).clamp(1, 999999)}'),
      TextButton(
        onPressed: (page + 1) * size < total ? () => onPage(page + 1) : null,
        child: const Text('Siguiente'),
      ),
    ],
  );
}

String statusLabel(dynamic value) =>
    const <String, String>{
      'ACTIVE': 'Activa',
      'PENDING_REVIEW': 'En revisión',
      'PENDING': 'En revisión',
      'VERIFIED': 'Verificada',
      'UNVERIFIED': 'Sin verificar',
      'OBSERVED': 'Observada',
      'SUSPENDED': 'Suspendida',
      'REJECTED': 'Rechazada',
      'INACTIVE': 'Inactiva',
      'DRAFT': 'Borrador',
      'ISSUED': 'Emitida',
      'REVOKED': 'Revocada',
      'ENROLLED': 'Matriculado',
      'COMPLETED': 'Completado',
      'WITHDRAWN': 'Retirado',
      'SUBMITTED': 'Enviada',
      'IN_REVIEW': 'En revisión',
      'REVIEWED': 'Revisada',
      'APPROVED': 'Aprobada',
      'FULFILLED': 'Completada',
    }[value] ??
    value?.toString() ??
    'Sin estado';
