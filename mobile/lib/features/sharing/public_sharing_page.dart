import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';
import 'package:dio/dio.dart';

import '../../core/api.dart';
import '../../core/credential_sharing.dart';
import '../../shared/workspace.dart';
import '../../shared/documents.dart';
import '../../shared/pdf_preview.dart';

class PublicSharingPage extends StatefulWidget {
  final AcademicApi api;
  final String? initialToken;
  const PublicSharingPage({super.key, required this.api, this.initialToken});
  @override
  State<PublicSharingPage> createState() => _PublicSharingState();
}

class _PublicSharingState extends State<PublicSharingPage> {
  final input = TextEditingController();
  String? token, error;
  Map<String, dynamic>? result;
  bool busy = false;
  int generation = 0;
  CancelToken? lookupRequest;
  final Map<String, Map<String, dynamic>> checks = {};
  @override
  void initState() {
    super.initState();
    if (widget.initialToken != null) lookup(widget.initialToken);
  }

  @override
  void dispose() {
    lookupRequest?.cancel();
    input.dispose();
    super.dispose();
  }

  @override
  void didUpdateWidget(covariant PublicSharingPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.initialToken != widget.initialToken &&
        widget.initialToken != null) {
      lookup(widget.initialToken);
    }
  }

  Future<void> lookup([String? raw]) async {
    final mine = ++generation;
    lookupRequest?.cancel();
    lookupRequest = CancelToken();
    final proof = credentialShareToken(raw ?? input.text);
    setState(() {
      result = null;
      checks.clear();
      token = null;
      error = null;
      busy = false;
    });
    if (proof == null) {
      setState(
        () => error = 'Pega un enlace de credenciales compartidas válido.',
      );
      return;
    }
    setState(() => busy = true);
    try {
      final response = await widget.api.sharedCredentials(
        proof,
        cancel: lookupRequest,
      );
      if (mounted && mine == generation) {
        setState(() {
          token = proof;
          result = response;
        });
      }
    } catch (e) {
      if (mounted &&
          mine == generation &&
          !(e is DioException && CancelToken.isCancel(e))) {
        setState(
          () => error = e is DioException && e.response?.statusCode == 404
              ? 'Este enlace venció, dejó de compartirse o no está disponible.'
              : apiError(e),
        );
      }
    } finally {
      if (mounted && mine == generation) setState(() => busy = false);
    }
  }

  Future<void> download(Map<String, dynamic> row) async {
    if (busy || token == null) return;
    final mine = generation;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final bytes = await widget.api.sharedDocument(
        token!,
        row['credentialId'] as String,
      );
      if (!mounted || mine != generation) return;
      final saved = await NativeDocuments.channel.invokeMethod<bool>(
        'savePdf',
        {'bytes': bytes, 'name': row['documentName'] ?? 'credencial.pdf'},
      );
      if (mounted && mine == generation && saved == true) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('PDF guardado en la ubicación que elegiste.'),
          ),
        );
      }
    } catch (e) {
      if (mounted && mine == generation) setState(() => error = apiError(e));
    } finally {
      if (mounted && mine == generation) setState(() => busy = false);
    }
  }

  Future<void> view(Map<String, dynamic> row) async {
    if (busy || token == null) return;
    final mine = generation, proof = token!;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await PdfPreviewPage.show(
        context,
        widget.api,
        row['documentName'] ?? 'credencial.pdf',
        () {
          if (!mounted || mine != generation) {
            throw const InputError(
              'La selección compartida cambió. Vuelve a consultarla.',
            );
          }
          return widget.api.sharedDocument(
            proof,
            row['credentialId'] as String,
          );
        },
      );
    } catch (e) {
      if (mounted && mine == generation) setState(() => error = apiError(e));
    } finally {
      if (mounted && mine == generation) setState(() => busy = false);
    }
  }

  Future<void> compare(Map<String, dynamic> row) async {
    if (busy || token == null) return;
    final mine = generation;
    final id = row['credentialId'] as String;
    setState(() {
      busy = true;
      error = null;
      checks.remove(id);
    });
    try {
      final file = await NativeDocuments.pick();
      if (file == null || !mounted || mine != generation) return;
      if (file.bytes.length < 5 ||
          String.fromCharCodes(file.bytes.take(4)) != '%PDF') {
        throw const InputError('Selecciona un PDF válido.');
      }
      final response = (await widget.api.dio.post<Map<String, dynamic>>(
        '/api/public/credential-shares/check-document/${Uri.encodeComponent(id)}',
        data: FormData.fromMap({'token': token, 'file': file.part()}),
      )).data!;
      if (mounted && mine == generation) setState(() => checks[id] = response);
    } catch (e) {
      if (mounted && mine == generation) setState(() => error = apiError(e));
    } finally {
      if (mounted && mine == generation) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Credenciales compartidas',
    api: widget.api,
    child: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        const Text(
          'Solo se muestran los documentos elegidos por su titular. Este enlace no da acceso a su cuenta ni permite modificar su perfil.',
        ),
        const SizedBox(height: 20),
        if (result == null) ...[
          TextField(
            controller: input,
            enabled: !busy,
            autocorrect: false,
            enableSuggestions: false,
            maxLength: 2000,
            decoration: const InputDecoration(
              labelText: 'Enlace compartido por el estudiante',
            ),
          ),
          const SizedBox(height: 12),
          FilledButton(
            onPressed: busy ? null : lookup,
            child: const Text('Consultar selección'),
          ),
        ],
        if (result == null)
          OutlinedButton.icon(
            onPressed: busy
                ? null
                : () async {
                    final scanned = await context.push<String>('/scan');
                    if (scanned != null && context.mounted) {
                      final proof = credentialShareToken(scanned);
                      if (proof != null) {
                        await lookup(proof);
                      } else if (context.mounted) {
                        context.go('/verify', extra: scanned);
                      }
                    }
                  },
            icon: const Icon(Icons.qr_code_scanner),
            label: const Text('Escanear QR'),
          ),
        if (busy)
          const Padding(
            padding: EdgeInsets.all(20),
            child: Center(child: CircularProgressIndicator()),
          ),
        if (error != null)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 16),
            child: Text(error!, style: const TextStyle(color: Colors.red)),
          ),
        if (result != null) ...[
          Text(
            '${(result!['items'] as List).length} documentos compartidos',
            style: Theme.of(context).textTheme.titleLarge,
          ),
          if (result!['expiresAt'] != null)
            Text('Acceso hasta ${result!['expiresAt']}'),
          TextButton(
            onPressed: busy ? null : () => lookup(token),
            child: const Text('Actualizar estados'),
          ),
          for (final value in result!['items'] as List)
            documentCard(Map<String, dynamic>.from(value as Map)),
          const Padding(
            padding: EdgeInsets.only(top: 16),
            child: Text(
              'Comparar un PDF comprueba su integridad y firma frente al firmante registrado. Una firma de prueba no acredita confianza de una autoridad certificadora.',
            ),
          ),
        ],
      ],
    ),
  );
  Widget documentCard(Map<String, dynamic> row) {
    final check = checks[row['credentialId']];
    final matches = check?['hashMatches'] == true;
    return Card(
      margin: const EdgeInsets.only(top: 16),
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(row['organization'] as String),
            const SizedBox(height: 6),
            Text(
              row['title'] as String,
              style: Theme.of(context).textTheme.titleLarge,
            ),
            const SizedBox(height: 12),
            Text('Titular del documento: ${row['holderName']}'),
            Text('${row['credentialType']} · ${row['issuedAt'] ?? ''}'),
            const SizedBox(height: 12),
            Text(
              row['status'] == 'REVOKED'
                  ? 'CREDENCIAL REVOCADA'
                  : 'Credencial emitida',
              style: TextStyle(
                fontWeight: FontWeight.bold,
                color: row['status'] == 'REVOKED' ? Colors.red : Colors.teal,
              ),
            ),
            Text('Institución en la plataforma: ${row['issuerStatus']}'),
            const SizedBox(height: 8),
            SelectableText(row['verificationCode'] as String),
            if (row['testSignature'] == true)
              const Text(
                'Firma con certificado de PRUEBA.',
                style: TextStyle(color: Colors.deepOrange),
              ),
            const SizedBox(height: 14),
            OutlinedButton.icon(
              onPressed: busy ? null : () => view(row),
              icon: const Icon(Icons.visibility_outlined),
              label: const Text('Ver diploma'),
            ),
            const SizedBox(height: 8),
            FilledButton.icon(
              onPressed: busy ? null : () => download(row),
              icon: const Icon(Icons.download),
              label: const Text('Descargar PDF original'),
            ),
            const SizedBox(height: 8),
            OutlinedButton.icon(
              onPressed: busy ? null : () => compare(row),
              icon: const Icon(Icons.file_present),
              label: const Text('Comparar mi PDF (hasta 5 MiB)'),
            ),
            if (check != null) ...[
              const SizedBox(height: 12),
              Text(
                matches
                    ? 'El PDF coincide exactamente con el registrado.'
                    : 'El PDF NO coincide con el registrado.',
                style: TextStyle(
                  fontWeight: FontWeight.bold,
                  color: matches ? Colors.teal : Colors.red,
                ),
              ),
              Text(
                !matches
                    ? 'Este archivo no acredita la credencial.'
                    : check['signature']['status'] == 'VALID'
                    ? 'Firma íntegra y firmante coincidente'
                    : check['signature']['status'] == 'UNSIGNED'
                    ? 'PDF sin firma criptográfica'
                    : 'Firma inválida, incompleta o firmante diferente',
              ),
              Text(
                'Estado al comprobar: ${check['registryStatus']} · Institución: ${check['issuerStatus']}',
              ),
              if (check['testSignature'] == true)
                const Text('Certificado de firma de prueba.'),
            ] else
              Padding(
                padding: const EdgeInsets.only(top: 12),
                child: Text(
                  row['signatureRecorded'] == true
                      ? 'Firma registrada; falta comprobar el PDF.'
                      : 'Sin firma criptográfica registrada.',
                ),
              ),
          ],
        ),
      ),
    );
  }
}
