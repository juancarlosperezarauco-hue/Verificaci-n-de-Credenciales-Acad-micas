# Recuperación de autenticador con dos revisores

Política elegida por el propietario el 01/12/2026. El contrato y las rutas están en
[MFA_ACCOUNT_RECOVERY_CONTRACT](MFA_ACCOUNT_RECOVERY_CONTRACT.md).

## Titular de la cuenta

1. Ingresa tu contraseña en el acceso institucional o de superadministración.
2. Si perdiste autenticador y respaldos, selecciona esa opción en el segundo factor.
3. Guarda tu código privado. Comparte con los revisores **solo el número de solicitud**.
4. Dos superadministradores distintos comprueban la identidad por un canal independiente.
5. En «Recupera tu autenticador», actualiza el estado. No se consulta continuamente.
6. Después de dos aprobaciones válidas, confirma tu contraseña para preparar el QR.
7. Introduce nuevamente la contraseña y el TOTP del nuevo autenticador.
8. Guarda los diez respaldos nuevos y confirma que los guardaste antes de ingresar.

La ruta web es `/mfa/recovery`; el código nunca viaja por URL. Se conserva en la
memoria y, si está disponible, en `sessionStorage` de la pestaña. En Android está
en Flutter Secure Storage, separado de la sesión y asociado al servidor seleccionado.
También se puede reanudar introduciendo manualmente el código privado. Ni contraseña
ni secreto TOTP se persisten en el cliente. El QR se elimina al cerrar o completar
la pantalla. Un código válido no permite recuperar una cuenta sin contraseña y
dos aprobaciones humanas. La pérdida de contraseña sigue un procedimiento distinto.

El factor anterior sigue activo hasta confirmar el nuevo TOTP. Al completar se
invalidan sesiones, desafíos y respaldos anteriores; la nueva sesión tiene MFA
verificado. Cancelar o agotar cinco intentos de confirmación conserva el factor
anterior. Los errores de contraseña del titular al preparar/cancelar y los de
confirmación comparten el mismo presupuesto persistente del caso, incluso desde
otra IP. Preparar otro QR no reinicia el presupuesto de intentos.

## Revisores

La web ofrece «Administración → Recuperación de accesos» y la APK un módulo del
mismo nombre para SUPER_ADMIN. El backend exige un superadministrador global
activo, MFA activo, una sesión verificada y la contraseña actual del revisor.
Si no tienes MFA, habilítalo en **Seguridad y sesiones de la web** e inicia sesión
con el segundo factor. El código privado y el QR del titular nunca se muestran
a los revisores.

La persona debe comprobar por separado la identidad: presencialmente o mediante
un contacto institucional previamente comprobado. No basta con recibir el número
de solicitud. La casilla de confirmación documenta esa responsabilidad; el software
no sustituye el procedimiento humano. No se añaden documentos personales ni texto
libre a la solicitud. Un rechazo cierra el caso. Se impiden autoaprobación, votos
repetidos y una tercera aprobación cuando ya hay dos válidas.

Se vuelve a comprobar la elegibilidad de los revisores al preparar y al confirmar.
Cambiar/deshabilitar su MFA o desactivar su cuenta invalida su aprobación. Puede
aprobar otro revisor elegible o el titular abrir otro caso. La configuración
ordinaria de MFA no puede finalizar una preparación de recuperación para saltarse
estas comprobaciones.

## Operación y límites

- Se requieren **dos revisores reales disponibles**. Si el titular es SUPER_ADMIN,
  deben ser otros dos: hacen falta al menos tres superadministradores en ese caso.
  No se crean revisores de producción ficticios ni se entregan cuentas compartidas.
- La solicitud vence en 24 horas; máximo tres por cuenta y día. Abrir otra cancela
  la anterior. El QR preparado dura hasta diez minutos, sin superar el vencimiento.
- El flujo sirve para SUPER_ADMIN y administradores de organización que ya tienen
  MFA. STUDENT conserva su identidad global y recuperación de contraseña propia.
- Cada voto conserva persona, generación MFA, decisión, método y fecha. La
  auditoría mantiene caso y actor; no registra contraseñas, OTP ni código privado.
- Flyway **V24** añade dos tablas y `user_mfa.pending_recovery_id`, que separa las
  preparaciones asistidas de las ordinarias. No modifica V1–V23 ni elimina datos.
- Un trabajo horario, sujeto a `app.security.maintenance-enabled`, elimina como
  máximo 100 casos cuyo vencimiento supera la retención de seguridad (30 días por
  defecto, configurable de 7 a 365). Elimina sus votos; conserva la auditoría.
- Las rutas sensibles mantienen no-store y límites de intentos. Las revisiones
  comparten un presupuesto por revisor, aunque cambie el UUID del caso.
- No requiere SMTP, Gemini ni otro servicio externo. Para usarlo en una institución
  faltan los responsables designados y su procedimiento de comprobación real.

## Validación

Pruebas locales: 16 casos nuevos con PostgreSQL 16/Flyway V24; 34 casos de seguridad
incluyendo regresión MFA/cifrado; 145 Angular; 35 Flutter y análisis sin observaciones.
Incluyen confirmaciones y aprobaciones concurrentes, restricciones SQL, aislamiento,
revocación, vigencia, conservación de preparaciones ajenas y guardado de respaldos
antes de guardar la sesión recuperada. La CI ejecuta además la suite completa y
aceptación real de solicitud/cancelación y pantalla de revisión en escritorio/móvil.
Las revisiones humanas de una institución y un teléfono físico siguen pendientes.
