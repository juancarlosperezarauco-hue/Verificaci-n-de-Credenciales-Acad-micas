# Avance del cierre 1–5 — 03/12/2026

La UAGRM está prevista para el piloto; la aceptación institucional y el logo/formato oficial no se presuponen.

1. **Correo:** probe privado de STARTTLS y autenticación implementado y probado con un servidor simulado, sin envío de mensajes. La contraseña de aplicación Gmail todavía está pendiente de que el titular la complete fuera del chat/Git. La activación y la entrega real no se han dado por aprobadas.
2. **Revisores:** el propietario propuso tres personas distintas, registradas en el plan privado, y se mantiene al titular de la cuenta inicial sin duplicarlo como otro revisor. El propietario aclaró que todavía no activó su MFA. Faltan la activación personal de cada autenticador y la aceptación de las invitaciones; la recuperación con dos revisores está implementada y probada, sin atribuirle aceptación humana.
3. **Piloto:** el recorrido automatizado existente se identificó como ensayo ficticio de UAGRM y registra un resumen de escenarios, separado de aceptación humana. Debe ejecutarse nuevamente con esta entrega. No se incorporaron personas o documentos reales a los fixtures.
4. **Certificados:** vista previa de borrador sin guardar, cinco modelos editables, datos de muestra, visor/descarga, contraste de texto institucional y composición de una página. Pasaron 12 pruebas enfocadas backend y 158 web. Se renderizaron e inspeccionaron muestras de certificado, diploma, título, reconocimiento y constancia. Formatos oficiales y conformidad institucional siguen pendientes de responsables.
5. **Android físico:** el usuario confirmó instalación e ingreso a la APK y a la web desde un TECNO Spark. Confirmó que la cámara leyó un QR de credencial inexistente y la aplicación mostró que no se encontró, que era el resultado esperado. Versión Android, credencial emitida, PDF y recuperación de red aún no están confirmados. La evidencia es reportada por el usuario, sin adjudicar observación directa al agente.

Ampliación posterior confirmada: selección de credenciales y QR compartido, sin acceso al perfil. Contrato en `CREDENTIAL_SHARING_CONTRACT.md`. Esta función requiere nueva versión de APK; las pruebas físicas de 0.3.0 no se atribuirán automáticamente a esa actualización.

## Preparación posterior de la validación

Se añadió una guía pública en `/pilot/validation` con 19 casos de los cinco puntos y exportación local JSON. Cada resultado lo indica la persona; el informe nunca concede aprobación institucional ni permisos. Android 0.4.1 añade Pruebas guiadas, versión/modelo/Android sin identificadores y comprobación pública de conexión; los seis casos físicos comienzan pendientes. El informe se puede copiar o guardar con el selector del sistema.

El probe Gmail conserva el modo sin envío por defecto. La opción explícita `--send-test` solo envía desde el Gmail configurado a ese mismo remitente, y distingue aceptación SMTP de recepción humana. No se ha ejecutado contra Gmail ni activado el correo real mientras falte la contraseña privada.

El responsable propuesto para el ensayo es el titular; su cargo oficial, la conformidad de la universidad y el formato/logo autorizado no están confirmados. Se revisaron visualmente las cinco muestras PDF ficticias, marcadas sin validez. La guía y el paquete de revisión no sustituyen esa conformidad.
