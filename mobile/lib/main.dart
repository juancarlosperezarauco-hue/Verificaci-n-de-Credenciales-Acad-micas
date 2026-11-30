import 'package:material_ui/material_ui.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'app.dart';
import 'core/api.dart';
import 'core/session.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final session = AcademicSession(SecureTokenStorage());
  try {
    await session.restore();
  } catch (_) {
    /* A missing local key requires signing in again. */
  }
  const endpoint = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'http://10.0.2.2:18080',
  );
  const storage = FlutterSecureStorage();
  var server = endpoint;
  try {
    final saved = await storage.read(key: 'academic_api_server_v1');
    if (saved != null) server = validateApiUrl(saved).origin;
  } catch (_) {
    /* Keep the build's endpoint when a local setting is unavailable. */
  }
  runApp(CredentialRoot(session: session, initialServer: server));
}

class CredentialRoot extends StatefulWidget {
  final AcademicSession session;
  final String initialServer;
  const CredentialRoot({
    super.key,
    required this.session,
    required this.initialServer,
  });
  @override
  State<CredentialRoot> createState() => _CredentialRootState();
}

class _CredentialRootState extends State<CredentialRoot> {
  late AcademicApi api = AcademicApi(widget.initialServer, widget.session);
  @override
  Widget build(BuildContext context) => CredentialApp(
    key: ValueKey(api.server),
    api: api,
    onServerChanged: (server) async {
      await const FlutterSecureStorage().write(
        key: 'academic_api_server_v1',
        value: server,
      );
      if (!mounted) return;
      final previous = api;
      setState(() => api = AcademicApi(server, widget.session));
      previous.dio.close(force: true);
    },
  );
}
