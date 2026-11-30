# Tenants y tipos de cuenta

Continuación del 30/11/2026 desde main a1dc9b8, rama codex/tenant-user-management.

Se conserva la arquitectura de credenciales: tablas compartidas con tenant_id,
consultas acotadas por institución, identidad estudiantil global y migraciones
V1–V23. El documento de HRCore fue descartado por el usuario; no se incorpora su
modelo de esquemas ni sus roles.

## Contrato aditivo

GET /api/access/me mantiene userId, tenantId, role, permissions y onboarding.
Añade scope (PLATFORM, TENANT o STUDENT) y tenant (null en cuentas globales).
El contexto institucional incluye id, name, slug, institutionType y status,
resueltos desde el principal autenticado y la base de datos. El cliente no puede
elegir otro tenant en este endpoint.

- SUPER_ADMIN: PLATFORM, sin tenant. Gestiona organizaciones y sus estados desde
  /superadmin/organizations. No obtiene acceso operativo a las instituciones.
- TENANT_ADMIN (ADMIN histórico): TENANT, administrador institucional protegido.
- CUSTOM (ISSUER/AUDITOR históricos): TENANT, equipo interno sujeto a permisos.
- STUDENT: STUDENT, identidad global; los vínculos no crean otra cuenta.

PATCH /api/access/users/{id}/enable reactiva únicamente un usuario CUSTOM del
tenant autenticado. Exige TENANT_ADMIN/ADMIN y USER_UPDATE. La desactivación
revoca sus sesiones para que no vuelvan a funcionar al reactivarlo. Ambos cambios
son idempotentes y auditados solo cuando cambia el estado. No se cambia la clave.

La selección de permisos admite el catálogo completo actual: el límite histórico
de 19 códigos no debe impedir usar los permisos académicos añadidos después.

## Validación requerida

Contextos separados de las tres clases de cuenta, dos instituciones distintas,
protección del administrador principal, rechazo de cambios entre tenants,
revocación persistente tras reactivación y nueva autenticación válida. Interfaz
con contexto institucional real, tipos de cuenta y confirmación de reactivación.
Los resultados ejecutados se documentan al terminar; definirlos no prueba su éxito.

## Comprobaciones locales

- Maven: 17 pruebas aprobadas en RbacIntegrationTests,
  OrganizationOnboardingIntegrationTests y SessionIntegrationTests, con H2.
- Angular: 120 pruebas aprobadas en ChromeHeadless y build de producción aprobado.
- La validación PostgreSQL 16/Flyway y la suite integrada se ejecutan en CI;
  Docker Desktop está detenido en este equipo. No se modifica la base de AWS
  para crear cuentas ficticias durante estas pruebas.

La cuenta SUPER_ADMIN existente de AWS se conserva; no se crea una segunda cuenta
ni se publican sus datos de acceso. Los nuevos campos de contexto son compatibles
con la APK 0.2.0 ya distribuida, que ignora campos JSON adicionales. Esta entrega
no recompila ni cambia el enlace de esa APK.
