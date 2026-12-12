import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import '../../core/api.dart';
import '../../core/credential_sharing.dart';
import '../../shared/workspace.dart';
import '../../shared/documents.dart';

import 'package:dio/dio.dart';

class VerifyPage extends StatefulWidget {
  final AcademicApi api;
  final String? initialCode;
  const VerifyPage({super.key, required this.api, this.initialCode});
  @override
  State<VerifyPage> createState() => _VerifyState();
}

class _VerifyState extends State<VerifyPage> {
  final code = TextEditingController();
  Map<String, dynamic>? result;
  String? error;
  bool busy = false;
  Future<void> checkFile() async {
    if (busy || result == null) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final file = await NativeDocuments.pick();
      if (file == null) return;
      if (file.bytes.length < 4 ||
          String.fromCharCodes(file.bytes.take(4)) != '%PDF') {
        throw const InputError('Selecciona el PDF del certificado.');
      }
      final data = (await widget.api.dio.post<Map<String, dynamic>>(
        '/api/public/credentials/${result!['verificationCode']}/check-document',
        data: FormData.fromMap({'file': file.part()}),
      )).data!;
      if (!mounted) return;
      final signature = data['signature'] as Map<String, dynamic>? ?? {};
      final matches = data['hashMatches'] == true;
      final validSignature =
          signature['status'] == 'VALID' &&
          signature['cryptographicValid'] == true &&
          signature['coversWholeDocument'] == true &&
          signature['signerMatches'] == true;
      final signatureText = !matches
          ? 'El archivo no corresponde a esta credencial.'
          : signature['status'] == 'UNSIGNED'
          ? 'PDF sin firma criptográfica.'
          : validSignature
          ? 'Firma íntegra y firmante coincidente.'
          : 'Firma inválida, incompleta o firmante diferente.';
      await showDialog<void>(
        context: context,
        builder: (context) => AlertDialog(
          title: const Text('Comprobación del archivo'),
          content: Text(
            [
              matches
                  ? 'El archivo coincide con el registrado.'
                  : 'El archivo NO coincide con el registrado.',
              signatureText,
              if (matches && validSignature)
                signature['certificateCurrentlyValid'] == true
                    ? 'El certificado de firma está dentro de su vigencia actual.'
                    : 'El certificado de firma está fuera de su vigencia actual.',
              'Estado del registro: ${data['registryStatus']}',
              'Estado de la institución: ${data['issuerStatus']}',
              if (data['testSignature'] == true)
                'Certificado de firma de prueba.',
            ].join('\n'),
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
  }

  @override
  void initState() {
    super.initState();
    if (widget.initialCode != null) {
      code.text = widget.initialCode!;
      lookup();
    }
  }

  @override
  void dispose() {
    code.dispose();
    super.dispose();
  }

  Future<void> lookup() async {
    if (busy) return;
    setState(() {
      result = null;
      error = null;
    });
    final shared = credentialShareToken(code.text);
    if (shared != null) {
      context.go('/shared-credentials', extra: shared);
      return;
    }
    final value = verificationCode(code.text);
    if (value == null) {
      setState(() => error = 'Escribe un código CRED válido o escanea su QR.');
      return;
    }
    setState(() {
      busy = true;
      error = null;
      result = null;
    });
    try {
      final row = await widget.api.verify(value);
      if (mounted) setState(() => result = row);
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Verificar documento',
    api: widget.api,
    child: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        const Text('Consulta el registro de una credencial en la plataforma.'),
        const SizedBox(height: 20),
        TextField(
          controller: code,
          enabled: !busy,
          autocorrect: false,
          onChanged: (_) => setState(() {
            result = null;
            error = null;
          }),
          decoration: const InputDecoration(
            labelText: 'Código de verificación',
            hintText: 'CRED-…',
          ),
          onSubmitted: (_) => lookup(),
        ),
        const SizedBox(height: 16),
        Wrap(
          spacing: 12,
          children: [
            FilledButton(
              onPressed: busy ? null : lookup,
              child: Text(busy ? 'Consultando…' : 'Consultar'),
            ),
            OutlinedButton.icon(
              onPressed: busy
                  ? null
                  : () async {
                      final scanned = await context.push<String>('/scan');
                      if (scanned != null && mounted) {
                        code.text = scanned;
                        lookup();
                      }
                    },
              icon: const Icon(Icons.qr_code_scanner),
              label: const Text('Escanear QR'),
            ),
          ],
        ),
        if (error != null)
          Padding(
            padding: const EdgeInsets.only(top: 20),
            child: Text(error!, style: const TextStyle(color: Colors.red)),
          ),
        if (result != null)
          Card(
            margin: const EdgeInsets.only(top: 24),
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    result!['title'] as String,
                    style: Theme.of(context).textTheme.titleLarge,
                  ),
                  const SizedBox(height: 12),
                  Text(result!['organization'] as String),
                  const SizedBox(height: 8),
                  Text(result!['holderName'] as String),
                  const SizedBox(height: 16),
                  Text(
                    result!['status'] == 'REVOKED'
                        ? 'CREDENCIAL REVOCADA'
                        : 'Registro emitido',
                    style: TextStyle(
                      fontWeight: FontWeight.bold,
                      color: result!['status'] == 'REVOKED'
                          ? Colors.red
                          : Colors.teal,
                    ),
                  ),
                  const SizedBox(height: 12),
                  Text(
                    'Estado actual de la institución: ${result!['issuerStatus']}',
                  ),
                  const SizedBox(height: 16),
                  const Text(
                    'Esta consulta comprueba el registro y su estado. No compara tu PDF, su firma, la acreditación educativa ni la validez legal.',
                  ),
                  if (result!['testSignature'] == true)
                    const Padding(
                      padding: EdgeInsets.only(top: 12),
                      child: Text(
                        'El documento tiene una firma de prueba.',
                        style: TextStyle(color: Colors.deepOrange),
                      ),
                    ),
                  const SizedBox(height: 16),
                  OutlinedButton.icon(
                    onPressed: busy ? null : checkFile,
                    icon: const Icon(Icons.file_present_outlined),
                    label: const Text('Comprobar mi PDF (hasta 5 MiB)'),
                  ),
                ],
              ),
            ),
          ),
      ],
    ),
  );
}
