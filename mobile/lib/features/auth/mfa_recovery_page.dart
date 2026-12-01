import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../core/api.dart';
import '../../core/mfa_recovery.dart';
import '../../core/session.dart';
import '../../shared/forms.dart';

class MfaRecoveryPage extends StatefulWidget {
  final AcademicApi api;
  final MfaRecoveryTicket? initialTicket;
  final TokenStorage? ticketStorage;
  const MfaRecoveryPage({
    super.key,
    required this.api,
    this.initialTicket,
    this.ticketStorage,
  });
  @override
  State<MfaRecoveryPage> createState() => _MfaRecoveryState();
}

class _MfaRecoveryState extends State<MfaRecoveryPage> {
  late final client = MfaRecoveryClient(widget.api);
  late final storage =
      widget.ticketStorage ?? MfaRecoveryTicketStorage(widget.api.server);
  final resume = TextEditingController(),
      password = TextEditingController(),
      code = TextEditingController();
  MfaRecoveryTicket? ticket;
  Map<String, dynamic>? progress, setup, result;
  bool busy = true;
  String? error;
  @override
  void initState() {
    super.initState();
    restore();
  }

  Future<void> restore() async {
    try {
      final current =
          widget.initialTicket ??
          MfaRecoveryTicket.parse(await storage.read() ?? '');
      if (!mounted) return;
      ticket = current;
      if (current != null) {
        await storage.write(current.code);
        progress = await client.status(current);
      }
    } catch (_) {
      error = 'No se pudo recuperar la solicitud guardada. Puedes introducir tu código privado.';
    }
    if (mounted) setState(() => busy = false);
  }

  Future<void> run(Future<void> Function() action) async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await action();
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) {
        password.clear();
        code.clear();
        setState(() => busy = false);
      }
    }
  }

  Future<void> refresh() async {
    progress = await client.status(ticket!);
    if (progress!['status'] != 'APPROVED' || progress!['approvals'] != 2) {
      setup = null;
    }
  }

  @override
  void dispose() {
    resume.dispose();
    password.dispose();
    code.dispose();
    setup = null;
    result = null;
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Recuperar autenticador')),
    body: Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 600),
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            const Text(
              'Dos superadministradores distintos deben comprobar tu identidad. La aprobación no sustituye tu contraseña ni la confirmación del nuevo autenticador.',
            ),
            const SizedBox(height: 20),
            if (error != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 16),
                child: Text(error!, style: const TextStyle(color: Colors.red)),
              ),
            if (busy) const LinearProgressIndicator(),
            if (ticket == null) ...[
              TextField(
                controller: resume,
                obscureText: true,
                autocorrect: false,
                enableSuggestions: false,
                maxLength: 80,
                decoration: const InputDecoration(
                  labelText: 'Código privado de recuperación',
                ),
              ),
              FilledButton(
                onPressed: busy
                    ? null
                    : () => run(() async {
                        final current = MfaRecoveryTicket.parse(resume.text);
                        if (current == null) {
                          throw const InputError(
                            'Revisa el formato del código privado.',
                          );
                        }
                        ticket = current;
                        await storage.write(current.code);
                        resume.clear();
                        await refresh();
                      }),
                child: const Text('Continuar solicitud'),
              ),
              const Text(
                'Si no tienes un código, inicia sesión con tu contraseña y solicita recuperar el autenticador.',
              ),
            ] else if (result != null) ...[
              Text(
                'Autenticador recuperado',
                style: Theme.of(context).textTheme.titleLarge,
              ),
              const SizedBox(height: 12),
              const Text(
                'Guarda estos respaldos en un lugar privado. Se muestran una sola vez; los anteriores y las sesiones anteriores quedaron invalidados.',
              ),
              const SizedBox(height: 16),
              for (final backup in result!['recoveryCodes'] as List)
                SelectableText(backup as String),
              const SizedBox(height: 20),
              FilledButton(
                onPressed: busy
                    ? null
                    : () => run(() async {
                        await widget.api.authenticate(
                          Map<String, dynamic>.from(result!['session'] as Map),
                        );
                        result = null;
                        if (context.mounted) {
                          context.go(widget.api.session.home);
                        }
                      }),
                child: const Text('Ya guardé los códigos; ingresar'),
              ),
            ] else ...[
              SelectableText('Solicitud: ${ticket!.id}'),
              const SizedBox(height: 12),
              const Text(
                'Comparte solo el número de solicitud con los revisores. Nunca compartas el código privado, tu contraseña o el QR.',
              ),
              ExpansionTile(
                title: const Text('Mostrar mi código privado'),
                children: [SelectableText(ticket!.code)],
              ),
              if (progress != null) ...[
                const SizedBox(height: 16),
                Text(
                  '${recoveryLabels[progress!['status']] ?? progress!['status']} · ${progress!['approvals']} de 2 aprobaciones válidas',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                Text(
                  'Vence: ${DateTime.parse(progress!['expiresAt'] as String).toLocal()}',
                ),
              ],
              TextButton(
                onPressed: busy ? null : () => run(refresh),
                child: const Text('Actualizar estado'),
              ),
              if (progress?['status'] == 'APPROVED' &&
                  progress?['approvals'] == 2) ...[
                const SizedBox(height: 16),
                if (setup != null) ...[
                  const Text(
                    'Escanea el QR o utiliza esta clave. El autenticador anterior continúa activo hasta confirmar.',
                  ),
                  Center(
                    child: QrImageView(
                      data: setup!['otpauthUri'] as String,
                      size: 220,
                      backgroundColor: Colors.white,
                    ),
                  ),
                  SelectableText(setup!['secret'] as String),
                  Text(
                    'Preparación válida hasta ${DateTime.parse(setup!['expiresAt'] as String).toLocal()}',
                  ),
                  const SizedBox(height: 16),
                ],
                TextField(
                  controller: password,
                  enabled: !busy,
                  obscureText: true,
                  maxLength: 128,
                  autocorrect: false,
                  enableSuggestions: false,
                  decoration: const InputDecoration(
                    labelText: 'Contraseña actual',
                  ),
                ),
                if (setup != null)
                  TextField(
                    controller: code,
                    enabled: !busy,
                    maxLength: 6,
                    keyboardType: TextInputType.number,
                    autofillHints: const [AutofillHints.oneTimeCode],
                    decoration: const InputDecoration(
                      labelText: 'Código del nuevo autenticador',
                    ),
                  ),
                FilledButton(
                  onPressed: busy
                      ? null
                      : () => run(() async {
                          if (password.text.isEmpty) {
                            throw const InputError(
                              'Escribe tu contraseña actual.',
                            );
                          }
                          if (setup == null) {
                            setup = await client.setup(ticket!, password.text);
                          } else {
                            if (!RegExp(r'^\d{6}$').hasMatch(code.text)) {
                              throw const InputError(
                                'Escribe el código de seis dígitos.',
                              );
                            }
                            result = await client.confirm(
                              ticket!,
                              password.text,
                              code.text,
                            );
                            setup = null;
                            await storage.delete();
                          }
                        }),
                  child: Text(
                    setup == null
                        ? 'Preparar autenticador'
                        : 'Confirmar y recuperar acceso',
                  ),
                ),
              ],
              if ({'PENDING_REVIEW', 'APPROVED'}.contains(progress?['status']))
                TextButton(
                  onPressed: busy
                      ? null
                      : () async {
                          if (!await confirmAction(
                            context,
                            'Cancelar recuperación',
                            'Tu autenticador actual seguirá activo.',
                          )) {
                            return;
                          }
                          if (!context.mounted) return;
                          final value = await showDialog<String>(
                            context: context,
                            builder: (context) => _CancelPassword(),
                          );
                          if (value == null || !mounted) return;
                          await run(() async {
                            await client.cancel(ticket!, value);
                            await storage.delete();
                            setup = null;
                            await refresh();
                          });
                        },
                  child: const Text('Cancelar recuperación'),
                ),
              TextButton(
                onPressed: busy
                    ? null
                    : () => run(() async {
                        await storage.delete();
                        ticket = null;
                        progress = null;
                        setup = null;
                      }),
                child: const Text('Usar otro código'),
              ),
            ],
            const SizedBox(height: 20),
            TextButton(
              onPressed: busy ? null : () => context.go('/login'),
              child: const Text('Volver al inicio de sesión'),
            ),
          ],
        ),
      ),
    ),
  );
}

class _CancelPassword extends StatefulWidget {
  @override
  State<_CancelPassword> createState() => _CancelPasswordState();
}

class _CancelPasswordState extends State<_CancelPassword> {
  final password = TextEditingController();
  @override
  void dispose() {
    password.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    title: const Text('Confirmar cancelación'),
    content: TextField(
      controller: password,
      obscureText: true,
      maxLength: 128,
      autocorrect: false,
      enableSuggestions: false,
      decoration: const InputDecoration(labelText: 'Contraseña actual'),
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('Volver'),
      ),
      FilledButton(
        onPressed: () {
          if (password.text.isNotEmpty) Navigator.pop(context, password.text);
        },
        child: const Text('Cancelar solicitud'),
      ),
    ],
  );
}
