# Selección de credenciales compartidas — 03/12/2026

## Resumen

El estudiante elige certificados de su expediente global, con filtros por institución/año/tipo, revisión y selección de todos los resultados. El QR representa una lista fija de documentos, hasta 200, sin añadir documentos futuros. Hasta 20 enlaces activos; vigencia opcional, renovación y revocación por el titular.

El destinatario consulta solo los documentos seleccionados y sus estados actuales, descarga el PDF original y compara un archivo recibido con la huella/firma registrada. No obtiene perfil, contacto, CI, matrícula, edición ni enlaces automáticos a reemplazos no seleccionados. Los datos impresos en cada PDF original permanecen en ese documento. Un PDF ya descargado no se elimina del equipo del destinatario al revocar el enlace.

Se mantienen los avances del cierre 1–5: vista previa de cinco plantillas antes de guardar, contraste legible, composición PDF de una página y probe Gmail sin enviar mensajes. El piloto institucional y el enrolamiento de MFA siguen requiriendo personas reales.

## Archivos modificados

- `backend/.../sharing/`: entidades de enlaces/selección, repositorio, consultas acotadas, servicio y controlador.
- `backend/.../security/{SecurityConfig,AuthRateLimitFilter}.java`, `identity/StudentSecurityService.java`, `audit/{AuditAction,AuditTrail}.java`: autorización, límites, invalidación al desactivar y auditoría sin tokens.
- `backend/.../templates/` y `credential/CredentialPdfService.java`: vista previa privada y composición PDF; contrato previo en `docs/PILOT_CLOSEOUT_CONTRACT.md`.
- `backend/src/test/.../CredentialSharingIntegrationTests.java`, `AuthRateIntegrationTests.java`, `TemplatePreviewIntegrationTests.java`, `CredentialPdfContrastTests.java`, `OperationalRateLimitTests.java`.
- `frontend/src/app/features/sharing/`: API, selección, pantallas privada/pública y pruebas. Rutas, navegación, perfil y verificación incorporan accesos al módulo.
- `frontend/nginx.conf`: página compartida sin caché, registro de acceso ni indexación.
- `frontend/src/app/features/templates/`: modelos editables, formulario de ejemplo y visor/descarga de borrador.
- `mobile/lib/core/credential_sharing.dart`, `mobile/lib/features/sharing/`, rutas, navegación y escáner: creación y verificación de QR de selección, guardado y comparación PDF.
- `mobile/platform/android/MainActivity.kt` y su copia en el árbol Android preparado: menú nativo de compartir y selector para guardar QR PNG; sin permisos adicionales de almacenamiento.
- `mobile/test/credential_sharing_test.dart`, `mobile/pubspec.yaml`, `mobile/README.md`.
- `e2e/tests/{credential-sharing,template-preview,academic-cycle}.spec.ts`: recorridos con datos ficticios y evidencia separada de aceptación humana.
- `scripts/verify-gmail.py`, `scripts/tests/test_gmail.py` y workflow privado: comprobación TLS/autenticación, sin envío de correo.

La lista exacta de archivos está en la PR 18.

## Migraciones

V26 `V26__selected_credential_sharing.sql` añade `credential_shares` y `credential_share_items`, índices y restricciones. Las claves foráneas compuestas impiden asociar a un enlace credenciales de otro estudiante global. No elimina ni reescribe migraciones anteriores. El principal STUDENT determina el titular; el cliente no puede elegir otro studentId/tenantId.

## Endpoints

- GET `/api/me/credential-shares`: resumen paginado del titular, sin token.
- POST `/api/me/credential-shares/selection`: resolver filtros, sin truncar más de 200 resultados.
- POST `/api/me/credential-shares`: selección concreta, etiqueta privada y vencimiento opcional.
- GET `/api/me/credential-shares/{id}`: detalle propio, sin token.
- POST `/api/me/credential-shares/{id}/rotate`: nuevo QR; invalida el anterior.
- DELETE `/api/me/credential-shares/{id}`: revocación idempotente para el titular.
- POST `/api/public/credential-shares/view`: prueba en cuerpo JSON.
- POST `/api/public/credential-shares/documents/{credentialId}`: PDF autorizado por selección.
- POST `/api/public/credential-shares/check-document/{credentialId}`: prueba multipart y comparación PDF.
- POST `/api/institution/templates/preview`: borrador privado, requiere TEMPLATE_MANAGE y no guarda versiones/documentos.

Contrato completo: `docs/CREDENTIAL_SHARING_CONTRACT.md`. URL compartida `/shared-credentials#token=…`; token aleatorio con hash, devuelto una vez. Las interfaces conservan la prueba solo en memoria y explican cómo guardar/renovar el QR. El escáner nunca cambia el servidor ni remite JWT a un origen leído del QR.

## Validación ejecutada

- 237 pruebas Java sobre una base nueva PostgreSQL 16, Flyway V1–V26 y ddl-auto=validate; cero fallos, errores u omisiones. Incluye claves foráneas, concurrencia del límite, aislamiento entre titulares/organizaciones, descarga, vencimiento, rotación, revocación, cuenta desactivada y presupuestos de frecuencia.
- 167 pruebas Angular y compilación de producción/gzip correctas. Aviso de presupuesto CSS preexistente en el estudio de imagen institucional; no impide compilar.
- Flutter: análisis sin observaciones y 42 pruebas correctas.
- Revisión visual de vistas de selección/consulta a 1440 y 390 px: sin desbordamiento de página ni errores de ejecución en el navegador. Son vistas con datos simulados; el recorrido integrado se registra aparte en CI.
- Cinco PDF ficticios renderizados e inspeccionados: certificado, diploma, título, reconocimiento y constancia, todos marcados sin validez.
- Escaneo de historial Git sin coincidencias de los patrones de secretos comprobados; no reemplaza la revisión de secretos genéricos.

APK 0.4.0+4 compilada en GitHub Actions 47188627761, firmada y publicada como versión universitaria preliminar. Paquete bo.edu.uagrm.credential_wallet, API mínima 24, objetivo 36; mantiene el certificado de firma existente. SHA-256: `f372c69d76c672b5b3c4439e3d1ca675cf0cd9879c387218ced1d8384e3b5056`. [Descarga publicada](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/releases/tag/android-v0.4.0).

El primer recorrido CI detectó interferencia de cuotas entre fixtures reutilizados y una comprobación ambigua de estado. Se aislaron usuarios/preparación sin desactivar ni relajar límites del servidor. El siguiente recorrido de navegador pasó; la preparación de los escenarios de carga posteriores excedía la cuota de altas acumulada entre ensayos. Un script con guardas de proyecto/contenedor/base limpia únicamente contadores de intentos del audit descartable entre escenarios, comprueba que las cuentas/instituciones/credenciales no cambian y mantiene el limitador real habilitado. Cuatro pruebas verifican que rechaza otro proyecto/base y solo toca esos contadores. El recorrido completo corregido y el despliegue se referencian en la PR antes de integrar. Las pruebas automatizadas no equivalen a aceptación institucional ni prueba de instalación/QR/PDF de esta versión en teléfono físico.

## Pendientes y riesgos

- La contraseña de aplicación Gmail permanece pendiente fuera del repositorio; no se activó SMTP real ni se enviaron correos externos.
- El titular de la cuenta inicial y una revisora propuesta están identificados en el plan privado. Falta una tercera persona y que cada responsable active su propio MFA. No se crearon identidades independientes ficticias.
- UAGRM está prevista para el piloto; faltan responsables, formatos/logo oficiales y aceptación real. Los fixtures no representan acreditación universitaria.
- El usuario reportó instalación/login y lectura de un QR inexistente en un TECNO Spark con APK 0.3.0. Faltan Android exacto, prueba positiva, PDF y recuperación de red para la APK nueva.
- El enlace concede lectura a quien lo posea y puede reenviarse; el titular puede revocarlo. Los PDFs conservan sus datos y firmas originales.
- La migración es aditiva. Si se vuelve a una versión previa, esa versión no atiende rutas de selección y su enum de auditoría puede no reconocer acciones nuevas; preservar el respaldo y preferir una corrección compatible antes que borrar auditoría/datos.
- Se conservan pendientes externos ya documentados: confianza PKI, red blockchain, Gemini, Firebase y aceptación/operación institucional; no se simulan como servicios activos.

## Commit y publicación

Implementación: `52f01c4` (API/V26), `d520dad` (web), `65a7b2a` (Android), `cf4601c6d90b2c9d62e3e822c1d413863ad88fe7` (fuente nativa conservada al preparar Android). La APK se compila desde este último commit. El commit final de documentación/enlace y el merge a main quedan identificados en [PR 18](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/pull/18).
