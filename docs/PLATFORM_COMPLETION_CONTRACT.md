# Cierre técnico de plataforma — 02/12/2026

Se continúa desde main 672bcc9 sin reconstruir tenants, roles ni estudiantes.
Las nuevas funciones se implementan en módulos separados. No se agregan cuentas
ficticias ni secretos al despliegue, y no se contratan servicios externos.

## Administradores globales y revisores

- GET `/api/platform/security/administrators`: lista paginada de superadministradores,
  estado de invitación y MFA, cantidad de revisores disponibles y capacidad de gestión.
- POST `/api/platform/security/administrators/invitations`: nombre, correo y
  confirmación de identidad del destinatario; exige SUPER_ADMIN global, sesión
  MFA verificada, contraseña actual y un TOTP nuevo del emisor. Devuelve una sola
  vez un código privado de activación, cuyo hash se conserva en la base.
- POST `/api/platform/security/administrators/invitations/{id}/revoke`: cancela la
  invitación con las mismas comprobaciones del emisor. Los mutadores comparten
  un límite de intentos por administrador, aunque cambie el UUID de destino.
- POST `/api/platform/security/administrators/{id}/status`: activar/desactivar
  una cuenta global existente, con confirmación reforzada. No permite cambiarse
  el estado a sí mismo, habilitar cuentas pendientes de invitación, ni dejar a la
  plataforma sin otra cuenta global activa. Revoca sesiones al desactivar.
- POST bajo `/api/auth/platform-invitations/{inspect,setup,confirm}`: el titular
  introduce el código privado, elige su contraseña y confirma el nuevo TOTP.
  Su cuenta permanece inactiva hasta completar el proceso. No se crea una sesión
  antes de confirmar TOTP; se entregan diez respaldos y una sesión verificada.
- Las invitaciones vencen en 24 horas, la preparación en diez minutos y cinco
  confirmaciones fallidas revocan la invitación. Preparar otro QR no reinicia el
  presupuesto. Se serializan gestión global y consumos para impedir carreras.
- No se admiten invitaciones para sobrescribir cuentas globales activas ni cuentas
  que ya fueron activadas. Las invitaciones vencidas/revocadas se pueden renovar
  para su destinatario pendiente, sin convertir empleados de tenant ni estudiantes.
- Se usa el cifrado MFA existente, los tickets viajan en cuerpos POST, las respuestas
  privadas llevan no-store y la auditoría no registra contraseñas, OTP ni tickets.
- Flyway V25 añade invitaciones y un registro de control global para serialización.
  V1–V24 se conservan. En H2 los tests preparan ese registro; PostgreSQL usa Flyway.

## Operación y correo

- El panel global mostrará configuración y preparación de correo, revisores, firma,
  servicios de IA y blockchain con estados explícitos. Configurado no significa
  comprobado ni habilitado para producción. No expone claves, hosts internos ni
  documentos personales y no hace llamadas a proveedores al abrir la pantalla.
- El correo real usa un overlay SMTP autenticado con STARTTLS obligatorio y
  verificación del nombre del servidor. Mantiene los servicios internos privados.
  La contraseña se guarda fuera de Git y del chat; su ausencia impide activar el
  overlay. Mailpit sigue siendo el entorno de pruebas.
- Gmail puede configurarse con el remitente facilitado por el propietario; requiere
  verificación en dos pasos y una contraseña de aplicación creada por el titular.
  No se envían mensajes de prueba a terceros automáticamente.
- Los ensayos de restauración/carga utilizan entornos aislados y cuentas ficticias.
  La aceptación de una institución, un teléfono físico, credenciales de proveedores,
  certificado institucional y elección de red blockchain son requisitos externos.
  No se sustituirán por resultados simulados presentados como reales.
# Ajuste de herramientas de compilación (2026-12-02)

La auditoría detectó nuevos avisos altos de `tar` en la cadena de instalación y generación de Angular CLI. `tar` 8 modifica la API de streams y no es compatible con los consumidores instalados; no se impondrá mediante un override.

El frontend conservará Angular 20, los builders oficiales `@angular/build`, `angular.json` y los comandos `npm start`, `npm test` y `npm run build`. Se sustituirá únicamente el lanzador completo de Angular CLI por el lanzador oficial `@angular-devkit/architect-cli` de la misma versión 20.3.42. El proyecto no necesita las funciones de instalación de paquetes ni de generación de proyectos de Angular CLI para compilar, servir o probar esta aplicación existente.

El control de dependencias retirará la excepción temporal de `tar`: todo hallazgo alto o crítico será bloqueante, también en dependencias de desarrollo. La sustitución debe superar compilación de producción, 152 pruebas Angular, arranque del servidor de desarrollo y auditoría sin altos/críticos. No se cambiarán las APIs de la aplicación ni la versión principal de Angular.

