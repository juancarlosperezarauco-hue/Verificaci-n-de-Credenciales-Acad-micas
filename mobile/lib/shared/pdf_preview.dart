import 'dart:async';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/api.dart';
import 'documents.dart';

/// Receives an authorized loader, never a URL or token from a scanned QR.
class PdfPreviewPage extends StatefulWidget {
  final AcademicApi api;
  final String name;
  final Future<Uint8List> Function() load;
  const PdfPreviewPage({
    super.key,
    required this.api,
    required this.name,
    required this.load,
  });
  static Future<void> show(
    BuildContext context,
    AcademicApi api,
    String name,
    Future<Uint8List> Function() load,
  ) async {
    await Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => PdfPreviewPage(api: api, name: name, load: load),
        fullscreenDialog: true,
      ),
    );
  }

  @override
  State<PdfPreviewPage> createState() => _PdfPreviewState();
}

class _PdfPreviewState extends State<PdfPreviewPage> {
  String? handle, error, initialToken;
  Uint8List? image;
  int pages = 0, page = 0;
  bool busy = true, saving = false, opening = false;
  final transform = TransformationController();

  @override
  void initState() {
    super.initState();
    initialToken = widget.api.session.token;
    widget.api.session.addListener(accessChanged);
    open();
  }

  void accessChanged() {
    if (widget.api.session.token != initialToken &&
        mounted &&
        ModalRoute.of(context)?.isCurrent == true) {
      unawaited(Navigator.of(context).maybePop());
    }
  }

  Future<void> closeHandle(String? value) async {
    if (value == null) return;
    try {
      await NativeDocuments.channel.invokeMethod<void>('closePdfPreview', {
        'handle': value,
      });
    } catch (_) {
      /* Activity disposal also releases the private file. */
    }
  }

  Future<void> open() async {
    if (opening) return;
    opening = true;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final bytes = await widget.load();
      if (!mounted || widget.api.session.token != initialToken) {
        bytes.fillRange(0, bytes.length, 0);
        return;
      }
      NativeDocuments.requirePdf(bytes);
      Map<String, dynamic>? value;
      try {
        value = await NativeDocuments.channel.invokeMapMethod<String, dynamic>(
          'openPdfPreview',
          {'bytes': bytes},
        );
      } finally {
        bytes.fillRange(0, bytes.length, 0);
      }
      final id = value?['handle'], count = value?['pages'];
      if (id is! String || count is! int || count < 1 || count > 30) {
        if (id is String) await closeHandle(id);
        throw const InputError('No se pudo abrir este PDF.');
      }
      if (!mounted || widget.api.session.token != initialToken) {
        await closeHandle(id);
        return;
      }
      handle = id;
      pages = count;
      await render(0);
    } catch (e) {
      if (mounted) {
        setState(() {
          busy = false;
          error = previewError(e);
        });
      }
    } finally {
      opening = false;
    }
  }

  void releaseImage() {
    final previous = image;
    image = null;
    if (previous != null) unawaited(MemoryImage(previous).evict());
  }

  Future<void> render(int index) async {
    if (handle == null || index < 0 || index >= pages) return;
    setState(() {
      busy = true;
      error = null;
      releaseImage();
    });
    try {
      final bytes = await NativeDocuments.channel.invokeMethod<Uint8List>(
        'renderPdfPage',
        {'handle': handle, 'page': index},
      );
      if (bytes == null || bytes.isEmpty || bytes.length > 8 * 1024 * 1024) {
        throw const InputError('No se pudo mostrar esta página.');
      }
      if (!mounted) return;
      transform.value = Matrix4.identity();
      setState(() {
        image = bytes;
        page = index;
      });
    } catch (e) {
      if (mounted) setState(() => error = previewError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> download() async {
    if (saving || busy) return;
    setState(() {
      saving = true;
      error = null;
    });
    try {
      // Recheck ownership/shared proof at the server instead of saving cached preview bytes.
      final bytes = await widget.load();
      if (!mounted || widget.api.session.token != initialToken) {
        bytes.fillRange(0, bytes.length, 0);
        return;
      }
      bool saved;
      try {
        saved = await NativeDocuments.saveBytes(bytes, widget.name);
      } finally {
        bytes.fillRange(0, bytes.length, 0);
      }
      if (mounted && saved) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('PDF guardado en la ubicación que elegiste.'),
          ),
        );
      }
    } catch (e) {
      final previous = handle;
      handle = null;
      await closeHandle(previous);
      if (mounted) {
        setState(() {
          releaseImage();
          pages = 0;
          page = 0;
          error = previewError(e);
        });
      }
    } finally {
      if (mounted) setState(() => saving = false);
    }
  }

  String previewError(Object e) => e is PlatformException
      ? 'No se pudo mostrar el PDF. Puedes reintentar o descargarlo.'
      : apiError(e);

  @override
  void dispose() {
    widget.api.session.removeListener(accessChanged);
    unawaited(closeHandle(handle));
    releaseImage();
    transform.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: const Text('Ver diploma'),
      actions: [
        IconButton(
          tooltip: 'Descargar PDF',
          onPressed: saving || busy ? null : download,
          icon: const Icon(Icons.download_outlined),
        ),
      ],
    ),
    body: SafeArea(
      child: Column(
        children: [
          if (error != null)
            Padding(
              padding: const EdgeInsets.all(16),
              child: Text(error!, style: const TextStyle(color: Colors.red)),
            ),
          Expanded(
            child: busy
                ? const Center(child: CircularProgressIndicator())
                : image != null
                ? InteractiveViewer(
                    transformationController: transform,
                    minScale: 1,
                    maxScale: 5,
                    child: Center(
                      child: Image.memory(
                        image!,
                        fit: BoxFit.contain,
                        gaplessPlayback: false,
                        semanticLabel:
                            'Página ${page + 1} de $pages del diploma',
                        errorBuilder: (_, _, _) =>
                            const Text('No se pudo mostrar la página.'),
                      ),
                    ),
                  )
                : Center(
                    child: TextButton(
                      onPressed: saving
                          ? null
                          : handle == null
                          ? open
                          : () => render(page),
                      child: const Text('Reintentar vista previa'),
                    ),
                  ),
          ),
          Padding(
            padding: const EdgeInsets.all(12),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                IconButton(
                  tooltip: 'Página anterior',
                  onPressed: busy || saving || page == 0
                      ? null
                      : () => render(page - 1),
                  icon: const Icon(Icons.chevron_left),
                ),
                Text(
                  pages == 0
                      ? 'Preparando documento…'
                      : 'Página ${page + 1} de $pages',
                ),
                IconButton(
                  tooltip: 'Página siguiente',
                  onPressed: busy || saving || page + 1 >= pages
                      ? null
                      : () => render(page + 1),
                  icon: const Icon(Icons.chevron_right),
                ),
              ],
            ),
          ),
        ],
      ),
    ),
  );
}
