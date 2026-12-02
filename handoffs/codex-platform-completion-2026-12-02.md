# Cierre técnico de plataforma — 02/12/2026

## Resultado

Invitación de superadministradores desde la web, activación individual con contraseña y MFA, revocación de invitaciones y desactivación/reactivación de cuentas con cierre de sesiones. Las operaciones sensibles del emisor exigen sesión MFA, contraseña y un TOTP nuevo. Se conserva la separación entre superadministradores globales, empleados institucionales y estudiantes globales.

Panel de preparación con agregados de revisores, correo, firmas y organizaciones. Distingue configuración y validación real, sin consultar proveedores ni divulgar secretos. Preparación de Gmail mediante archivo privado y overlay SMTP autenticado con STARTTLS obligatorio; no se activa envío sin credencial del propietario.

Se eliminó la cadena vulnerable `@angular/cli → pacote/node-gyp → tar`. Los builders oficiales de Angular 20 ahora se ejecutan con `@angular-devkit/architect-cli` 0.2003.42. `npm start`, `npm test` y `npm run build` siguen disponibles; para desactivar watch se utiliza `--no-watch`. Node 24 en desarrollo, CI e imagen de compilación. La antigua excepción de seguridad de tar fue retirada.

## Archivos

- Backend: `security/PlatformAdminService`, `PlatformAdminController`, `PlatformAdminInvitation`, sus repositorios y V25; agregados de MFA, consulta de usuarios, eventos de auditoría y presupuesto de peticiones. `platform/PlatformReadinessController`.
- Correo: `mail/MailDeliveryPolicy`, `AuthenticatedMailConfiguration` y worker; configuración de producción, `compose.smtp.yml`, helper SMTP y scripts de arranque AWS; `scripts/prepare-gmail.ps1`.
- Web: API de administradores, tres pantallas independientes, rutas, navegación lateral y enlace de activación desde login.
- Herramientas: manifiesto/lock frontend, lanzador Architect, README, configuración de esquema, Dockerfile, auditoría npm y pipeline.
- Pruebas: integración de administradores y políticas SMTP, 7 pruebas Angular nuevas, 4 recorridos Playwright nuevos entre escritorio/móvil, límites de Compose y permisos SMTP en Linux.
- Contratos y operación: `docs/PLATFORM_COMPLETION_CONTRACT.md`, `docs/PLATFORM_ADMINISTRATORS.md`, `docs/security/DEV_TAR_ADVISORY.md`.

## Migración

**V25** crea `platform_access_control` y `platform_admin_invitations`, con controles de unicidad, identidad confirmada, TTL y presupuesto de intentos. No altera V1–V24 ni incorpora cuentas nuevas por sí misma. La cuenta invitada se crea inactiva a través del servicio. Roles runtime y migración siguen separados; los privilegios por defecto cubren las nuevas tablas.

## Endpoints

- GET `/api/platform/security/administrators`.
- POST `/api/platform/security/administrators/invitations`.
- POST `/api/platform/security/administrators/invitations/{id}/revoke`.
- POST `/api/platform/security/administrators/{id}/status`.
- POST `/api/auth/platform-invitations/inspect`, `/setup`, `/confirm`.
- GET `/api/platform/operations/readiness`.

Las pruebas privadas se envían por cuerpo POST, nunca por URL. Los tickets/seeds no aparecen en directorios ni auditoría y las respuestas llevan `no-store`.

## Validación local comprobada

- **217 pruebas Java/PostgreSQL 16, cero fallos y cero omitidas**, con Flyway V1–V25 y `ddl-auto=validate` en una base nueva aislada. Incluye activación simultánea, doble creación con TOTP reutilizado, vencimiento/revocación, cinco fallos persistentes, cierre de sesiones y separación de tenants.
- **152 pruebas Angular**, compilación de producción y gzip correctos con Architect.
- `npm run audit:security`: **cero vulnerabilidades**, inventarios general y producción; 4 pruebas del control, sin excepción de tar.
- `npm start` en loopback 4307: HTTP 200 y raíz Angular servida; el proceso de prueba se cerró.
- Compose SMTP y secretos obligatorios verificados sin conexiones externas; las pruebas de permisos POSIX se ejecutan en CI Linux.

La primera ejecución contra una base antigua colisionó con un fixture existente; la batería válida se ejecutó en otra base nueva. Las comprobaciones completas de CI, navegadores, contenedores y despliegue se registran en la [PR 17](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/pull/17), que debe comprobarse antes de integrar.

## Límites y pendientes externos

El remitente Gmail fue facilitado por el propietario; falta completar su contraseña de aplicación fuera del chat/Git y comprobar conexión y entrega. El archivo privado ya preparado no equivale a SMTP activado. El servidor conserva Mailpit mientras no se active correo real.

Hace falta que la persona titular active MFA y que dos personas distintas acepten sus invitaciones. No se crean revisores ficticios ni se vincula un autenticador controlado por el agente a cuentas del usuario.

La APK 0.3.0 conserva compatibilidad con la API; esta entrega añade administración de invitaciones en la web y no publica una APK diferente. Siguen requiriendo participación o configuración externa: teléfono físico, piloto institucional, formatos aprobados, certificados PKI y confianza institucional, red/custodia blockchain, Gemini, Firebase, canal de alertas y evidencia periódica de restauración fuera del servidor. Los scripts y pruebas existentes no sustituyen esas validaciones.

## Commit y publicación

Implementación y corrección de herramientas: `d68509fb04721d6c06e281a1f8c4db0a3be5982b`, precedido por `97d3cdc`, `f884a9a` y `254b946`. El commit posterior de esta entrega agrega el presente handoff y sincroniza únicamente el campo Node del lock. El head final y el merge quedan identificados en la PR 17; no se publica directamente en main sin comprobar CI.
