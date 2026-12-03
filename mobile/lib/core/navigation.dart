import 'session.dart';

String? accessRedirect(AcademicSession session, String path) {
  final public = {
    '/login',
    '/register/student',
    '/register/organization',
    '/recover',
    '/recover-mfa',
    '/server',
    '/validation',
    '/verify',
    '/shared-credentials',
    '/scan',
  };
  if (!session.signedIn) return public.contains(path) ? null : '/login';
  if ({
    '/login',
    '/register/student',
    '/register/organization',
  }.contains(path)) {
    return session.home;
  }
  if (public.contains(path)) return null;
  if (session.isStudent) {
    return {
          '/history',
          '/share',
          '/profile',
          '/consents',
          '/requests',
          '/notifications',
          '/security',
          '/identity',
        }.contains(path)
        ? null
        : session.home;
  }
  if (session.isPlatform) {
    return {'/platform', '/platform/mfa-recovery'}.contains(path)
        ? null
        : session.home;
  }
  if (session.onboarding && !{'/organization', '/branding'}.contains(path)) {
    return '/organization';
  }
  final permissions = <String, String>{
    '/students': 'STUDENT_VIEW',
    '/credentials': 'CREDENTIAL_VIEW',
    '/academic': 'ACADEMIC_VIEW',
    '/requests': 'REQUEST_VIEW',
    '/organization': 'ORGANIZATION_VIEW',
    '/branding': 'ORGANIZATION_VIEW',
    '/team': 'USER_VIEW',
    '/roles': 'ROLE_VIEW',
    '/identity': 'IDENTITY_REVIEW',
  };
  if (path == '/institution') return null;
  final permission = permissions[path];
  return permission != null && session.can(permission) ? null : session.home;
}
