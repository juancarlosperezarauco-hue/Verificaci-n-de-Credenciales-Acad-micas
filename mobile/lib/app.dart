import 'package:material_ui/material_ui.dart';
import 'package:go_router/go_router.dart';

import 'core/api.dart';
import 'core/credential_sharing.dart';
import 'core/navigation.dart';
import 'features/auth/login_page.dart';
import 'features/auth/register_page.dart';
import 'features/auth/recover_page.dart';
import 'core/mfa_recovery.dart';
import 'features/auth/mfa_recovery_page.dart';
import 'features/institution/mfa_recovery_review_page.dart';
import 'features/auth/server_page.dart';
import 'features/profile/consents_page.dart';
import 'features/profile/security_page.dart';
import 'features/profile/identity_page.dart';
import 'features/notifications/notifications_page.dart';
import 'features/institution/dashboard_page.dart';
import 'features/institution/students_page.dart';
import 'features/institution/credentials_page.dart';
import 'features/institution/organization_page.dart';
import 'features/institution/access_page.dart';
import 'features/institution/platform_page.dart';
import 'features/institution/branding_page.dart';
import 'features/academic/academic_page.dart';
import 'features/requests/requests_page.dart';
import 'features/history/history_page.dart';
import 'features/profile/profile_page.dart';
import 'features/verify/verify_page.dart';
import 'features/verify/scanner_page.dart';
import 'features/sharing/student_sharing_page.dart';
import 'features/sharing/public_sharing_page.dart';
import 'features/validation/validation_page.dart';

class CredentialApp extends StatefulWidget {
  final AcademicApi api;
  final Future<void> Function(String)? onServerChanged;
  const CredentialApp({super.key, required this.api, this.onServerChanged});
  @override
  State<CredentialApp> createState() => _AppState();
}

class _AppState extends State<CredentialApp> {
  late final GoRouter router = GoRouter(
    initialLocation: '/history',
    refreshListenable: widget.api.session,
    redirect: (context, state) {
      return accessRedirect(widget.api.session, state.uri.path);
    },
    routes: [
      GoRoute(
        path: '/validation',
        builder: (context, state) => ValidationPage(api: widget.api),
      ),
      GoRoute(
        path: '/share',
        builder: (context, state) => StudentSharingPage(api: widget.api),
      ),
      GoRoute(
        path: '/shared-credentials',
        builder: (context, state) => PublicSharingPage(
          api: widget.api,
          initialToken: state.extra is String
              ? state.extra as String
              : credentialShareToken(
                  'https://localhost/shared-credentials#${state.uri.fragment}',
                ),
        ),
      ),
      GoRoute(
        path: '/recover-mfa',
        builder: (context, state) => MfaRecoveryPage(
          api: widget.api,
          initialTicket: state.extra is MfaRecoveryTicket
              ? state.extra as MfaRecoveryTicket
              : null,
        ),
      ),
      GoRoute(
        path: '/platform/mfa-recovery',
        builder: (context, state) => MfaRecoveryReviewPage(api: widget.api),
      ),
      GoRoute(
        path: '/identity',
        builder: (context, state) => IdentityPage(api: widget.api),
      ),
      GoRoute(
        path: '/branding',
        builder: (context, state) => BrandingPage(api: widget.api),
      ),
      GoRoute(
        path: '/register/student',
        builder: (context, state) => RegisterPage(api: widget.api),
      ),
      GoRoute(
        path: '/register/organization',
        builder: (context, state) =>
            RegisterPage(api: widget.api, institution: true),
      ),
      GoRoute(
        path: '/recover',
        builder: (context, state) => RecoverPage(api: widget.api),
      ),
      GoRoute(
        path: '/server',
        builder: (context, state) => ServerPage(
          api: widget.api,
          onChange:
              widget.onServerChanged ??
              (_) async {
                throw const InputError('La configuración no está disponible.');
              },
        ),
      ),
      GoRoute(
        path: '/institution',
        builder: (context, state) => InstitutionDashboardPage(api: widget.api),
      ),
      GoRoute(
        path: '/organization',
        builder: (context, state) => OrganizationPage(api: widget.api),
      ),
      GoRoute(
        path: '/students',
        builder: (context, state) => InstitutionStudentsPage(api: widget.api),
      ),
      GoRoute(
        path: '/credentials',
        builder: (context, state) =>
            InstitutionCredentialsPage(api: widget.api),
      ),
      GoRoute(
        path: '/academic',
        builder: (context, state) => AcademicPage(api: widget.api),
      ),
      GoRoute(
        path: '/requests',
        builder: (context, state) => RequestsPage(api: widget.api),
      ),
      GoRoute(
        path: '/team',
        builder: (context, state) => AccessPage(api: widget.api),
      ),
      GoRoute(
        path: '/roles',
        builder: (context, state) => AccessPage(api: widget.api, roles: true),
      ),
      GoRoute(
        path: '/platform',
        builder: (context, state) => PlatformPage(api: widget.api),
      ),
      GoRoute(
        path: '/consents',
        builder: (context, state) => ConsentsPage(api: widget.api),
      ),
      GoRoute(
        path: '/notifications',
        builder: (context, state) => NotificationsPage(api: widget.api),
      ),
      GoRoute(
        path: '/security',
        builder: (context, state) => StudentSecurityPage(api: widget.api),
      ),
      GoRoute(
        path: '/login',
        builder: (context, state) => LoginPage(api: widget.api),
      ),
      GoRoute(
        path: '/history',
        builder: (context, state) => HistoryPage(api: widget.api),
      ),
      GoRoute(
        path: '/profile',
        builder: (context, state) => ProfilePage(api: widget.api),
      ),
      GoRoute(
        path: '/verify',
        builder: (context, state) =>
            VerifyPage(api: widget.api, initialCode: state.extra as String?),
      ),
      GoRoute(path: '/scan', builder: (context, state) => const ScannerPage()),
    ],
  );
  @override
  void dispose() {
    router.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => MaterialApp.router(
    title: 'Credenciales académicas',
    debugShowCheckedModeBanner: false,
    routerConfig: router,
    theme: ThemeData(
      useMaterial3: true,
      brightness: Brightness.light,
      colorScheme: ColorScheme.fromSeed(
        seedColor: const Color(0xff2563eb),
        brightness: Brightness.light,
      ),
      scaffoldBackgroundColor: const Color(0xfff8fafc),
      inputDecorationTheme: const InputDecorationTheme(
        border: OutlineInputBorder(),
      ),
      appBarTheme: const AppBarTheme(
        backgroundColor: Colors.white,
        surfaceTintColor: Colors.white,
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(minimumSize: const Size(48, 48)),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(minimumSize: const Size(48, 46)),
      ),
    ),
  );
}
