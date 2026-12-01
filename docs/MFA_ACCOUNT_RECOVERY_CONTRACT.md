# Recuperación asistida de MFA con doble revisión

Política elegida por el usuario el 01/12/2026: dos superadministradores distintos
deben comprobar la identidad y autorizar la recuperación. El solicitante no puede
aprobar su propio caso. Se conserva la identidad global de estudiantes y el RBAC.

## Condiciones

- Es un reemplazo de autenticador para cuentas institucionales y de plataforma
  con MFA activo. El titular conoce su contraseña y obtiene primero el desafío
  normal de login. La recuperación de contraseña del estudiante conserva su flujo.
- El desafío válido se consume al abrir la solicitud. Se devuelve un código
  privado aleatorio de 256 bits, mostrado únicamente al titular y almacenado como
  hash. No se envía por URL ni se muestra a revisores.
- Cada caso vence en 24 horas y cada cuenta puede iniciar hasta tres por día.
  Abrir otro cancela el caso anterior. La solicitud recoge una categoría de pérdida,
  sin nuevos archivos de identidad ni campos libres de documentos personales.
- Para aprobar, cada revisor debe ser SUPER_ADMIN global activo, tener MFA activo
  y una sesión verificada, confirmar su contraseña y declarar cómo comprobó la
  identidad por un canal independiente. Se registra una sola decisión por revisor.
- Se requieren dos aprobaciones válidas; un rechazo cierra el caso. Aprobar un caso
  no cambia el acceso ni entrega un autenticador a los revisores.
- El titular presenta código privado y contraseña actual para configurar su nuevo
  TOTP. Debe confirmar un código del nuevo autenticador. El factor anterior sigue
  activo hasta ese momento. El preparado vence en diez minutos; cinco errores de
  confirmación o contraseña de titular cancelan el caso. Ese presupuesto se
  conserva aunque cambie la IP o se prepare otro QR.
- La finalización es atómica y de un solo uso: cambia la generación MFA, invalida
  códigos/desafíos antiguos, revoca sesiones anteriores y entrega una nueva sesión
  verificada y diez respaldos al titular. Comprueba de nuevo cuenta/organización,
  generación y elegibilidad de ambos revisores.
- Los campos secretos usan no-store y respuestas/representaciones redactadas.
  Los eventos de auditoría identifican caso y actor, sin contraseñas, TOTP, código
  privado ni texto libre. Los casos siguen la retención de seguridad (30 días por
  defecto), con limpieza acotada de casos vencidos.

## API añadida

POST bajo `/api/auth/mfa/account-recovery`:

- `/request`: `challengeToken`, `reason` → `id`, `recoveryToken`, `expiresAt`.
- `/status`: `id`, `recoveryToken` → estado, vencimiento y aprobaciones válidas.
- `/setup`: los anteriores y `password` → secreto/URI TOTP preparados.
- `/confirm`: los anteriores y `password`, `code` → sesión y códigos de respaldo.
- `/cancel`: identificadores y `password` → cierre del caso.

Solo SUPER_ADMIN:

- GET `/api/platform/security/mfa-account-recovery?page=0&size=10`: resumen paginado
  con cuenta/organización, estado, aprobaciones y capacidad de revisión actual.
- POST `/{id}/reviews`: `decision`, `method`, `identityConfirmed`, `password`.

Las acciones públicas no crean una sesión hasta confirmar el nuevo TOTP. Los
errores de prueba de titularidad responden de manera genérica y tienen límites de
intentos. Se agrega únicamente Flyway V24; no se editan V1–V23. El flujo puede
probarse sin SMTP externo porque el código privado se entrega directamente al
titular, junto con las dos comprobaciones humanas independientes.

Operación: hacen falta dos revisores elegibles; si el solicitante es superadmin,
deben ser otros dos. La revisión real exige responsables y un procedimiento de
comprobación de identidad; los tests con cuentas ficticias no sustituyen esa labor.
