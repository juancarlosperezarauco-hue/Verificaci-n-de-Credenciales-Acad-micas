import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import '../../core/api.dart';
import '../../core/mfa_recovery.dart';
import '../../shared/forms.dart';

class LoginPage extends StatefulWidget {
  final AcademicApi api;
  const LoginPage({super.key, required this.api});
  @override
  State<LoginPage> createState() => _LoginState();
}

class _LoginState extends State<LoginPage> {
  final form = GlobalKey<FormState>();
  final email = TextEditingController(), password = TextEditingController();
  final organization = TextEditingController(),
      mfaCode = TextEditingController();
  String account = 'STUDENT';
  Map<String, dynamic>? challenge;
  bool busy = false, obscure = true;
  String? error;
  @override
  void dispose() {
    email.dispose();
    password.dispose();
    organization.dispose();
    mfaCode.dispose();
    super.dispose();
  }

  Future<void> submit() async {
    if (busy || !form.currentState!.validate()) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      if (challenge != null) {
        await widget.api.verifyMfa(
          challenge!['challengeToken'] as String,
          mfaCode.text,
        );
      } else {
        final result = await widget.api.login(
          email.text,
          password.text,
          account: account,
          organizationSlug: organization.text,
        );
        if (mounted && result != null) setState(() => challenge = result);
        password.clear();
      }
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> recoverMfa() async {
    if (busy || challenge == null) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final ticket = await MfaRecoveryClient(widget.api)
          .request(challenge!['challengeToken'] as String);
      if (mounted) {
        challenge = null;
        mfaCode.clear();
        context.go('/recover-mfa', extra: ticket);
      }
    } catch (e) {
      if (mounted) setState(() => error = apiError(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Credenciales académicas')),
    body: Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 480),
        child: ListView(
          padding: const EdgeInsets.all(24),
          shrinkWrap: true,
          children: [
            if (widget.api.session.sessionExpired)
              Padding(
                padding: const EdgeInsets.only(bottom: 20),
                child: Semantics(
                  liveRegion: true,
                  child: const Text(
                    'Tu sesión terminó. Inicia sesión nuevamente para continuar.',
                  ),
                ),
              ),
            const Icon(
              Icons.school_outlined,
              size: 56,
              color: Color(0xff2563eb),
            ),
            const SizedBox(height: 20),
            Text(
              'Tu comunidad académica',
              style: Theme.of(context).textTheme.headlineMedium,
            ),
            const SizedBox(height: 12),
            const Text(
              'Estudiantes e instituciones, conectados en una misma plataforma.',
            ),
            const SizedBox(height: 28),
            Form(
              key: form,
              child: Column(
                children: [
                  if (challenge == null) ...[
                    DropdownButtonFormField<String>(
                      isExpanded: true,
                      initialValue: account,
                      decoration: const InputDecoration(
                        labelText: 'Tipo de cuenta',
                      ),
                      items: const [
                        DropdownMenuItem(
                          value: 'STUDENT',
                          child: Text('Estudiante'),
                        ),
                        DropdownMenuItem(
                          value: 'INSTITUTION',
                          child: Text('Institución y equipo'),
                        ),
                        DropdownMenuItem(
                          value: 'SUPER_ADMIN',
                          child: Text('Administración de plataforma'),
                        ),
                      ],
                      onChanged: busy
                          ? null
                          : (value) => setState(() {
                              account = value!;
                              error = null;
                            }),
                    ),
                    const SizedBox(height: 16),
                    if (account == 'INSTITUTION') ...[
                      TextFormField(
                        controller: organization,
                        enabled: !busy,
                        autocorrect: false,
                        decoration: const InputDecoration(
                          labelText: 'Identificador de la organización',
                          hintText: 'universidad-demo',
                        ),
                        validator: requiredText,
                      ),
                      const SizedBox(height: 16),
                    ],
                    TextFormField(
                      controller: email,
                      enabled: !busy,
                      keyboardType: TextInputType.emailAddress,
                      autofillHints: const [AutofillHints.username],
                      decoration: const InputDecoration(
                        labelText: 'Correo electrónico',
                      ),
                      validator: validEmail,
                    ),
                    const SizedBox(height: 16),
                    TextFormField(
                      controller: password,
                      enabled: !busy,
                      obscureText: obscure,
                      autocorrect: false,
                      enableSuggestions: false,
                      autofillHints: const [AutofillHints.password],
                      decoration: InputDecoration(
                        labelText: 'Contraseña',
                        suffixIcon: IconButton(
                          tooltip: obscure
                              ? 'Mostrar contraseña'
                              : 'Ocultar contraseña',
                          onPressed: () => setState(() => obscure = !obscure),
                          icon: Icon(
                            obscure
                                ? Icons.visibility_outlined
                                : Icons.visibility_off_outlined,
                          ),
                        ),
                      ),
                      validator: (v) => v == null || v.isEmpty
                          ? 'Escribe tu contraseña.'
                          : null,
                      onFieldSubmitted: (_) => submit(),
                    ),
                  ] else ...[
                    TextButton(
                      onPressed: busy ? null : recoverMfa,
                      child: const Text('Perdí mi autenticador y mis códigos'),
                    ),
                    const Text(
                      'Verifica tu acceso con el código de tu aplicación de autenticación o un código de recuperación.',
                    ),
                    const SizedBox(height: 16),
                    TextFormField(
                      controller: mfaCode,
                      enabled: !busy,
                      autocorrect: false,
                      enableSuggestions: false,
                      decoration: const InputDecoration(
                        labelText: 'Código de verificación',
                      ),
                      validator: requiredText,
                      onFieldSubmitted: (_) => submit(),
                    ),
                    TextButton(
                      onPressed: busy
                          ? null
                          : () => setState(() {
                              challenge = null;
                              mfaCode.clear();
                              error = null;
                            }),
                      child: const Text('Volver al acceso'),
                    ),
                  ],
                  if (error != null)
                    Padding(
                      padding: const EdgeInsets.only(top: 16),
                      child: Text(
                        error!,
                        style: const TextStyle(color: Colors.red),
                        semanticsLabel: error,
                      ),
                    ),
                  const SizedBox(height: 24),
                  FilledButton(
                    onPressed: busy ? null : submit,
                    child: Text(
                      busy
                          ? 'Ingresando…'
                          : challenge != null
                          ? 'Confirmar acceso'
                          : 'Ingresar',
                    ),
                  ),
                  if (challenge == null) ...[
                    TextButton(
                      onPressed: busy
                          ? null
                          : () => context.go(
                              account == 'STUDENT'
                                  ? '/register/student'
                                  : '/register/organization',
                            ),
                      child: Text(
                        account == 'STUDENT'
                            ? 'Crear cuenta de estudiante'
                            : 'Registrar una institución',
                      ),
                    ),
                    if (account == 'STUDENT')
                      TextButton(
                        onPressed: busy ? null : () => context.go('/recover'),
                        child: const Text('Olvidé mi contraseña'),
                      ),
                  ],
                  TextButton(
                    onPressed: busy ? null : () => context.go('/verify'),
                    child: const Text(
                      'Verificar un documento sin iniciar sesión',
                    ),
                  ),
                  TextButton(
                    onPressed: busy ? null : () => context.go('/recover-mfa'),
                    child: const Text(
                      'Continuar una recuperación de autenticador',
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 20),
            Text(
              'Servidor: ${Uri.parse(widget.api.server).host}',
              textAlign: TextAlign.center,
            ),
            TextButton(
              onPressed: busy ? null : () => context.go('/server'),
              child: const Text('Configurar servidor'),
            ),
            TextButton(
              onPressed: busy ? null : () => context.go('/validation'),
              child: const Text('Pruebas guiadas de esta APK'),
            ),
          ],
        ),
      ),
    ),
  );
}
