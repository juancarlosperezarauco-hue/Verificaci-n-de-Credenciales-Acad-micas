import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:dio/dio.dart';

import '../../core/api.dart';
import '../../shared/documents.dart';
import '../../shared/workspace.dart';
import 'validation_report.dart';

class ValidationPage extends StatefulWidget {
  final AcademicApi api;
  const ValidationPage({super.key, required this.api});
  @override
  State<ValidationPage> createState() => _ValidationState();
}

class _ValidationState extends State<ValidationPage> {
  final results = <String, String>{};
  Map<String, String> device = {};
  final startedAt = DateTime.now().toUtc().toIso8601String();
  bool busy = false;
  int? probeStatus;
  String? message, error;
  @override
  void initState() {
    super.initState();
    loadDevice();
  }

  Future<void> loadDevice() async {
    try {
      final value = await NativeDocuments.channel
          .invokeMapMethod<Object?, Object?>('diagnostics');
      if (mounted) setState(() => device = safeDeviceDetails(value ?? {}));
    } catch (_) {
      if (mounted) {
        setState(
          () => error = 'No se pudieron leer la versión y los datos de Android. Reintenta o indícalos al responsable de la prueba.',
        );
      }
    }
  }

  Future<void> probe() async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
      message = null;
      probeStatus = null;
    });
    try {
      final response = await widget.api.dio.get<Map<String, dynamic>>(
        '/api/public/credentials/CRED-00000000000000000000000000000000',
        options: Options(validateStatus: (s) => s == 200 || s == 400),
      );
      if (response.data == null ||
          !(response.statusCode == 400 && response.data?['message'] is String ||
              response.statusCode == 200 &&
                  response.data?['verificationCode'] is String)) {
        throw const InputError(
          'El servidor no devolvió una respuesta reconocida.',
        );
      }
      if (mounted) {
        setState(() {
          probeStatus = response.statusCode;
          message = 'La API respondió. Esta consulta comprueba la conexión; no sustituye las pruebas de cámara, certificados y PDF.';
        });
      }
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  String report() => const JsonEncoder.withIndent('  ').convert(
    handsetReport(device, results, startedAt, probeStatus: probeStatus),
  );
  Future<void> copy() async {
    try {
      await Clipboard.setData(ClipboardData(text: report()));
      if (mounted) {
        setState(
          () => message = 'Informe copiado. Contiene únicamente datos de versión y tus resultados indicados.',
        );
      }
    } catch (_) {
      if (mounted) {
        setState(
          () => error =
              'No se pudo copiar el informe. Puedes guardarlo como archivo.',
        );
      }
    }
  }

  Future<void> save() async {
    if (busy) return;
    setState(() => busy = true);
    try {
      final done = await NativeDocuments.channel.invokeMethod<bool>(
        'saveValidationReport',
        {
          'bytes': Uint8List.fromList(utf8.encode(report())),
          'name': 'validacion-android.json',
        },
      );
      if (mounted && done == true) {
        setState(
          () => message = 'Informe guardado. Su origen es una prueba indicada por la persona; no es aceptación institucional.',
        );
      }
    } catch (_) {
      if (mounted) {
        setState(
          () => error = 'No se pudo guardar el informe. Puedes copiarlo.',
        );
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Workspace(
    title: 'Pruebas guiadas',
    api: widget.api,
    child: ListView(
      padding: const EdgeInsets.all(24),
      children: [
        const Text(
          'Marca cada resultado después de probarlo en este teléfono. Ningún caso se aprueba automáticamente y el informe no autoriza emisiones ni recuperaciones MFA.',
        ),
        const SizedBox(height: 16),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Versión instalada y teléfono',
                  style: Theme.of(context).textTheme.titleLarge,
                ),
                const SizedBox(height: 12),
                Text(
                  'App: ${device['appVersion'] ?? 'Pendiente'} · compilación ${device['versionCode'] ?? '—'}',
                ),
                Text(
                  'Equipo: ${device['manufacturer'] ?? '—'} ${device['model'] ?? ''}',
                ),
                Text(
                  'Android: ${device['androidVersion'] ?? '—'} · API ${device['apiLevel'] ?? '—'}',
                ),
                TextButton(
                  onPressed: busy ? null : loadDevice,
                  child: const Text('Volver a leer datos'),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        FilledButton.icon(
          onPressed: busy ? null : probe,
          icon: const Icon(Icons.wifi_tethering),
          label: const Text('Comprobar conexión con el servidor'),
        ),
        if (busy)
          const Padding(
            padding: EdgeInsets.all(16),
            child: Center(child: CircularProgressIndicator()),
          ),
        if (message != null)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 12),
            child: Text(message!, style: const TextStyle(color: Colors.indigo)),
          ),
        if (error != null)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 12),
            child: Text(error!, style: const TextStyle(color: Colors.red)),
          ),
        for (final c in handsetCases)
          Card(
            margin: const EdgeInsets.only(top: 16),
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    c.title,
                    style: const TextStyle(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 8),
                  Text(c.expected),
                  const SizedBox(height: 12),
                  DropdownButtonFormField<String>(
                    initialValue: results[c.id] ?? 'PENDING',
                    isExpanded: true,
                    decoration: InputDecoration(
                      labelText: 'Resultado: ${c.title}',
                    ),
                    items: [
                      for (final r in handsetResults.entries)
                        DropdownMenuItem(
                          value: r.key,
                          child: Text(r.value, overflow: TextOverflow.ellipsis),
                        ),
                    ],
                    onChanged: (value) {
                      if (value != null) setState(() => results[c.id] = value);
                    },
                  ),
                ],
              ),
            ),
          ),
        const SizedBox(height: 20),
        const Text(
          'Los resultados se conservan mientras esta pantalla esté abierta. Copia o guarda el informe antes de salir. No incluye contraseñas, cuentas, CI, enlaces compartidos ni documentos.',
        ),
        const SizedBox(height: 16),
        Wrap(
          spacing: 12,
          runSpacing: 8,
          children: [
            FilledButton(
              onPressed: busy ? null : save,
              child: const Text('Guardar informe'),
            ),
            OutlinedButton(
              onPressed: busy ? null : copy,
              child: const Text('Copiar informe'),
            ),
          ],
        ),
      ],
    ),
  );
}
