import 'dart:ui' as ui;

import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../core/api.dart';
import '../../core/credential_sharing.dart';
import '../../shared/workspace.dart';
import '../../shared/documents.dart';
import '../../shared/forms.dart';

class StudentSharingPage extends StatefulWidget {
  final AcademicApi api;
  const StudentSharingPage({super.key, required this.api});
  @override
  State<StudentSharingPage> createState() => _StudentSharingState();
}

class _StudentSharingState extends State<StudentSharingPage> {
  final selection = CredentialSelection();
  final label = TextEditingController();
  Map<String, dynamic> filters = {'institutions': [], 'years': [], 'types': []};
  List<dynamic> rows = [], shares = [];
  int page = 0, total = 0, sharePage = 0, shareTotal = 0;
  String? institution, type, error, message;
  int? year, expiry;
  String? generatedId, generatedUrl;
  bool loading = false, busy = false, review = false;
  static const path = '/api/me/credential-shares';
  @override
  void initState() {
    super.initState();
    loadFilters();
    load();
    loadShares();
  }

  @override
  void dispose() {
    label.dispose();
    super.dispose();
  }

  Map<String, dynamic> get filter => {
    'institutionId': ?institution,
    'year': ?year,
    'type': ?type,
  };
  Future<void> loadFilters() async {
    try {
      final data = await widget.api.filters();
      if (mounted) setState(() => filters = data);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    }
  }

  Future<void> load([int next = 0]) async {
    if (loading) return;
    setState(() => loading = true);
    try {
      final response = await widget.api.history(
        page: next,
        institution: institution,
        year: year,
        type: type,
      );
      if (mounted) {
        setState(() {
          rows = response['items'] as List;
          total = (response['total'] as num).toInt();
          page = next;
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          error = apiError(e);
          rows = [];
        });
      }
    } finally {
      if (mounted) setState(() => loading = false);
    }
  }

  Future<void> loadShares([int next = 0]) async {
    try {
      final response = await widget.api.get(
        path,
        query: {'page': next, 'size': 10},
      );
      if (mounted) {
        setState(() {
          shares = response['items'] as List;
          shareTotal = (response['total'] as num).toInt();
          sharePage = next;
        });
      }
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    }
  }

  void toggle(Map<String, dynamic> row) {
    try {
      setState(() {
        if (selection.contains(row['credentialId'] as String)) {
          selection.remove(row['credentialId'] as String);
        } else {
          selection.add([row]);
        }
      });
    } catch (e) {
      setState(() => error = apiError(e));
    }
  }

  Future<void> selectAll() async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final values = await widget.api.selectCredentials(filter);
      if (mounted) setState(() => selection.add(values));
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> create() async {
    if (busy || !review || selection.items.isEmpty) return;
    setState(() {
      busy = true;
      error = null;
      generatedUrl = null;
      generatedId = null;
    });
    try {
      final response = await widget.api.post(path, {
        'label': label.text,
        'credentialIds': selection.items.map((c) => c['credentialId']).toList(),
        'expiresInDays': expiry,
      });
      if (!mounted) return;
      showQr(response);
      setState(() {
        selection.clear();
        review = false;
      });
      await loadShares();
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  void showQr(Map<String, dynamic> result) {
    setState(() {
      generatedId = result['id'] as String;
      generatedUrl = credentialShareUrl(
        widget.api.server,
        result['token'] as String,
      );
      message = 'Guarda o comparte este QR antes de salir. Renovarlo después desactiva el QR anterior.';
    });
  }

  Future<void> saveQr() async {
    if (busy || generatedUrl == null) return;
    setState(() => busy = true);
    try {
      final image = await QrPainter(
        data: generatedUrl!,
        version: QrVersions.auto,
        errorCorrectionLevel: QrErrorCorrectLevel.M,
        gapless: true,
        eyeStyle: const QrEyeStyle(color: Colors.black),
        dataModuleStyle: const QrDataModuleStyle(color: Colors.black),
      ).toImage(400);
      final recorder = ui.PictureRecorder();
      final canvas = ui.Canvas(recorder);
      canvas.drawColor(Colors.white, ui.BlendMode.src);
      canvas.drawImage(image, const ui.Offset(40, 40), ui.Paint());
      final picture = recorder.endRecording();
      final output = await picture.toImage(480, 480);
      final bytes = await output.toByteData(format: ui.ImageByteFormat.png);
      output.dispose();
      picture.dispose();
      image.dispose();
      if (bytes == null) {
        throw const InputError('No se pudo generar la imagen.');
      }
      final saved = await NativeDocuments.channel.invokeMethod<bool>('saveQr', {
        'bytes': bytes.buffer.asUint8List(),
        'name': 'mis-credenciales-qr.png',
      });
      if (mounted && saved == true) {
        setState(() => message = 'QR guardado en la ubicación que elegiste.');
      }
    } catch (e) {
      if (mounted) {
        setState(
          () => error = e is PlatformException
              ? 'No se pudo guardar el QR. Puedes copiar el enlace.'
              : apiError(e),
        );
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> share() async {
    if (generatedUrl == null) return;
    try {
      await NativeDocuments.channel.invokeMethod<void>('shareCredentialLink', {
        'url': generatedUrl,
      });
    } catch (_) {
      if (mounted) {
        setState(
          () => error =
              'No se pudo abrir el menú de compartir. Puedes copiar el enlace.',
        );
      }
    }
  }

  Future<void> manage(Map<String, dynamic> row, String action) async {
    if (busy) return;
    final id = row['id'] as String;
    if (action == 'detail') {
      setState(() => busy = true);
      try {
        final detail = await widget.api.get('$path/$id');
        if (!mounted) return;
        await showDialog<void>(
          context: context,
          builder: (context) => AlertDialog(
            title: Text(row['label'] as String),
            content: SizedBox(
              width: double.maxFinite,
              child: ListView(
                shrinkWrap: true,
                children: [
                  for (final item in detail['items'] as List)
                    ListTile(
                      title: Text(item['title'] as String),
                      subtitle: Text(
                        '${item['organization']} · ${item['status'] == 'REVOKED' ? 'Revocada' : 'Emitida'}',
                      ),
                    ),
                ],
              ),
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(context),
                child: const Text('Cerrar'),
              ),
            ],
          ),
        );
      } catch (e) {
        if (mounted) setState(() => error = apiError(e));
      } finally {
        if (mounted) setState(() => busy = false);
      }
      return;
    }
    if (!await confirmAction(
      context,
      action == 'rotate' ? 'Renovar QR' : 'Dejar de compartir',
      action == 'rotate'
          ? 'El enlace y QR anteriores dejarán de funcionar. Guarda y comparte el nuevo.'
          : 'El enlace y QR dejarán de permitir consultas y descargas. Los certificados permanecen en tu expediente.',
    )) {
      return;
    }
    if (!mounted) return;
    setState(() {
      busy = true;
      error = null;
      if (generatedId == id) {
        generatedUrl = null;
        generatedId = null;
      }
    });
    try {
      if (action == 'rotate') {
        final response = await widget.api.post('$path/$id/rotate', {});
        if (mounted) showQr(response);
      } else {
        await widget.api.remove('$path/$id');
        if (mounted) {
          setState(() => message = 'Dejaste de compartir esta selección.');
        }
      }
      await loadShares(sharePage);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Compartir mis credenciales',
    api: widget.api,
    child: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        const Text(
          'Elige qué certificados y diplomas mostrar. Quien reciba tu QR podrá consultar y descargar solo esta selección, sin entrar a tu cuenta ni modificar tu perfil.',
        ),
        const SizedBox(height: 12),
        const Text(
          'Los PDF conservan los datos impresos por la institución. Los documentos nuevos no se añaden a un QR existente.',
        ),
        if (error != null)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 16),
            child: Text(error!, style: const TextStyle(color: Colors.red)),
          ),
        if (message != null)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 16),
            child: Text(message!, style: const TextStyle(color: Colors.indigo)),
          ),
        if (generatedUrl != null)
          Card(
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Tu selección está lista',
                    style: Theme.of(context).textTheme.titleLarge,
                  ),
                  const SizedBox(height: 12),
                  Center(
                    child: QrImageView(
                      data: generatedUrl!,
                      size: 240,
                      backgroundColor: Colors.white,
                      errorCorrectionLevel: QrErrorCorrectLevel.M,
                      padding: const EdgeInsets.all(16),
                    ),
                  ),
                  SelectableText(generatedUrl!),
                  const SizedBox(height: 12),
                  Wrap(
                    spacing: 12,
                    runSpacing: 8,
                    children: [
                      FilledButton(
                        onPressed: busy ? null : share,
                        child: const Text('Compartir enlace'),
                      ),
                      OutlinedButton(
                        onPressed: busy ? null : saveQr,
                        child: const Text('Guardar QR'),
                      ),
                      TextButton(
                        onPressed: () async {
                          await Clipboard.setData(
                            ClipboardData(text: generatedUrl!),
                          );
                          if (mounted) {
                            setState(() => message = 'Enlace copiado.');
                          }
                        },
                        child: const Text('Copiar enlace'),
                      ),
                    ],
                  ),
                  const Text(
                    'Cualquiera que tenga el enlace podrá ver la selección. Una descarga ya realizada permanece en el equipo de quien la recibió.',
                  ),
                ],
              ),
            ),
          ),
        const SizedBox(height: 24),
        Text(
          '1. Elige tus documentos',
          style: Theme.of(context).textTheme.titleLarge,
        ),
        const SizedBox(height: 16),
        DropdownButtonFormField<String>(
          initialValue: institution,
          decoration: const InputDecoration(labelText: 'Institución'),
          isExpanded: true,
          items: [
            const DropdownMenuItem<String>(value: null, child: Text('Todas')),
            for (final i in filters['institutions'] as List)
              DropdownMenuItem(
                value: i['id'] as String,
                child: Text(
                  i['name'] as String,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
          ],
          onChanged: loading || busy
              ? null
              : (v) {
                  setState(() => institution = v);
                  load();
                },
        ),
        const SizedBox(height: 12),
        DropdownButtonFormField<int>(
          initialValue: year,
          decoration: const InputDecoration(labelText: 'Año'),
          items: [
            const DropdownMenuItem<int>(value: null, child: Text('Todos')),
            for (final y in filters['years'] as List)
              DropdownMenuItem(value: (y as num).toInt(), child: Text('$y')),
          ],
          onChanged: loading || busy
              ? null
              : (v) {
                  setState(() => year = v);
                  load();
                },
        ),
        const SizedBox(height: 12),
        DropdownButtonFormField<String>(
          initialValue: type,
          decoration: const InputDecoration(labelText: 'Tipo de documento'),
          isExpanded: true,
          items: [
            const DropdownMenuItem<String>(value: null, child: Text('Todos')),
            for (final t in filters['types'] as List)
              DropdownMenuItem(value: t as String, child: Text(t)),
          ],
          onChanged: loading || busy
              ? null
              : (v) {
                  setState(() => type = v);
                  load();
                },
        ),
        const SizedBox(height: 12),
        Text('$total resultados · ${selection.items.length} seleccionados'),
        TextButton(
          onPressed: busy || loading || total == 0 ? null : selectAll,
          child: const Text('Seleccionar todos los resultados'),
        ),
        if (loading)
          const Center(child: CircularProgressIndicator())
        else if (rows.isEmpty)
          const Text('No hay documentos emitidos para estos filtros.')
        else
          for (final item in rows)
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              value: selection.contains(item['credentialId'] as String),
              onChanged: busy
                  ? null
                  : (_) => toggle(Map<String, dynamic>.from(item as Map)),
              title: Text(item['title'] as String),
              subtitle: Text(
                '${item['organization']} · ${item['credentialType']}\n${item['status'] == 'REVOKED' ? 'Revocada: se mostrará con este estado' : 'Emitida'}',
              ),
            ),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            TextButton(
              onPressed: loading || busy || page == 0
                  ? null
                  : () => load(page - 1),
              child: const Text('Anterior'),
            ),
            Text('Página ${page + 1}'),
            TextButton(
              onPressed: loading || busy || (page + 1) * 10 >= total
                  ? null
                  : () => load(page + 1),
              child: const Text('Siguiente'),
            ),
          ],
        ),
        if (selection.items.isNotEmpty) ...[
          const Divider(height: 32),
          Text(
            '2. Revisa tu selección (${selection.items.length})',
            style: Theme.of(context).textTheme.titleLarge,
          ),
          for (final c in selection.items)
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(c['title'] as String),
              subtitle: Text('${c['organization']} · ${c['credentialType']}'),
              trailing: IconButton(
                tooltip: 'Quitar ${c['title']}',
                onPressed: busy
                    ? null
                    : () => setState(
                        () => selection.remove(c['credentialId'] as String),
                      ),
                icon: const Icon(Icons.close),
              ),
            ),
          if (!review)
            FilledButton(
              onPressed: busy ? null : () => setState(() => review = true),
              child: const Text('Continuar con estos documentos'),
            )
          else ...[
            TextField(
              controller: label,
              maxLength: 140,
              enabled: !busy,
              decoration: const InputDecoration(
                labelText: 'Nombre privado de esta selección',
                hintText: 'Ej. Postulación a una empresa',
              ),
            ),
            const SizedBox(height: 12),
            DropdownButtonFormField<int>(
              initialValue: expiry,
              isExpanded: true,
              decoration: const InputDecoration(
                labelText: 'Vigencia del enlace',
              ),
              items: const [
                DropdownMenuItem<int>(
                  value: null,
                  child: Text('Sin vencimiento'),
                ),
                DropdownMenuItem(value: 7, child: Text('7 días')),
                DropdownMenuItem(value: 30, child: Text('30 días')),
                DropdownMenuItem(value: 90, child: Text('90 días')),
                DropdownMenuItem(value: 365, child: Text('1 año')),
              ],
              onChanged: busy ? null : (v) => setState(() => expiry = v),
            ),
            const SizedBox(height: 12),
            FilledButton(
              onPressed: busy ? null : create,
              child: const Text('Generar QR de esta selección'),
            ),
          ],
        ],
        const Divider(height: 40),
        Text(
          'Selecciones compartidas',
          style: Theme.of(context).textTheme.titleLarge,
        ),
        const SizedBox(height: 12),
        const Text(
          'Renovar un QR desactiva el anterior. Dejar de compartir bloquea nuevas consultas y descargas.',
        ),
        if (shares.isEmpty)
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 20),
            child: Text('Todavía no creaste enlaces para compartir.'),
          ),
        for (final value in shares)
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    value['label'] as String,
                    style: const TextStyle(fontWeight: FontWeight.bold),
                  ),
                  Text(
                    '${value['count']} documentos · ${{'ACTIVE': 'Activo', 'REVOKED': 'Desactivado', 'EXPIRED': 'Vencido'}[value['status']]}',
                  ),
                  Text(
                    value['expiresAt'] == null
                        ? 'Sin vencimiento'
                        : 'Vence: ${value['expiresAt']}',
                  ),
                  Wrap(
                    spacing: 8,
                    children: [
                      TextButton(
                        onPressed: busy
                            ? null
                            : () => manage(
                                Map<String, dynamic>.from(value as Map),
                                'detail',
                              ),
                        child: const Text('Ver selección'),
                      ),
                      if (value['status'] == 'ACTIVE') ...[
                        TextButton(
                          onPressed: busy
                              ? null
                              : () => manage(
                                  Map<String, dynamic>.from(value as Map),
                                  'rotate',
                                ),
                          child: const Text('Renovar QR'),
                        ),
                        TextButton(
                          onPressed: busy
                              ? null
                              : () => manage(
                                  Map<String, dynamic>.from(value as Map),
                                  'revoke',
                                ),
                          child: const Text('Dejar de compartir'),
                        ),
                      ],
                    ],
                  ),
                ],
              ),
            ),
          ),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            TextButton(
              onPressed: busy || sharePage == 0
                  ? null
                  : () => loadShares(sharePage - 1),
              child: const Text('Anteriores'),
            ),
            TextButton(
              onPressed: busy || (sharePage + 1) * 10 >= shareTotal
                  ? null
                  : () => loadShares(sharePage + 1),
              child: const Text('Más selecciones'),
            ),
          ],
        ),
      ],
    ),
  );
}
