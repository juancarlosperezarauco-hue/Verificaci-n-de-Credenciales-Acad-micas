# Actividades y certificados con modelos Word

## Resumen

Un módulo institucional para crear actividades, elegir el documento y su modelo, seleccionar estudiantes con datos contextuales opcionales y preparar borradores. Los modelos Word son versiones privadas cifradas y se convierten a PDF con un servicio LibreOffice aislado. Las cuentas globales, documentos anteriores, firma, QR, revocación, solicitudes y contratos de la APK se conservan. Sin notificaciones push.

## Archivos

- Backend: paquete `academic` (API y lotes), `credential` (campos, referencias y PDF), `template` (Word, versiones, conversión), límites operativos y referencias del mantenimiento de archivos.
- Frontend: `features/activities`, modelos de plantillas, tablero de documentos, rutas, permisos y navegación.
- Infraestructura: `document-service`, `compose.documents.yml`, scripts de inicio AWS y workflow `verify.yml`.
- Contratos y uso: `docs/UNIFIED_ACTIVITIES_CONTRACT.md`, `docs/WORD_CERTIFICATE_MODELS.md`.

## Migraciones

- V27: datos adicionales, claves de creación, lotes idempotentes y referencias compuestas de actividad/participación/documento.
- V28: modelo Word privado por versión de plantilla y referencia protegida frente a limpieza automática.
- Ambas son aditivas; no se reescriben migraciones existentes ni documentos emitidos.

## Endpoints

- `/api/institution/activities`: GET paginado y POST.
- `/api/institution/activities/{id}`: GET detalle; `/participants`: GET; `/preview`: POST; `/drafts`: POST.
- `/api/institution/templates/word`: POST multipart; `/word/example`: GET; `/{id}/word`: GET.
- Los endpoints existentes de PDF, firma, emisión y descarga siguen disponibles.

## Verificación local

- PostgreSQL 16: 28 migraciones aplicadas y validadas; 250 pruebas correctas (la prueba nativa condicional se ejecuta por separado).
- Angular: 176 pruebas correctas y compilación de producción correcta.
- Word y PDF nativos: 10 pruebas correctas, incluyendo campos divididos entre segmentos, tablas, encabezados, QR, rechazo de macros/referencias externas y rechazo de acciones ejecutables en PDF.
- Inspección visual del PDF nativo: una página, acentos, campos opcionales, distribución y QR legibles.
- Historial Git: búsqueda de patrones de secretos sin hallazgos; no es garantía de ausencia de cualquier secreto genérico.
- CI agrega recorrido web de Word en escritorio y móvil y comprueba límites de despliegue. Consultar los checks del PR para el resultado de la revisión remota y el commit que efectivamente se integra.

## Límites y operación

- La auditoría remota detectó CVE-2026-59281 en Spring Web 6.2.19. Se mantiene visible como excepción temporal y exacta por arquitectura: el backend no utiliza EscapedErrors ni vistas HTML, y las pruebas impiden introducir ese uso y comprueban errores JSON. No se declara reparada la biblioteca. La corrección 6.2.20 requiere soporte comercial; revisar la excepción antes de su vencimiento o de añadir vistas HTML. Fuente: https://spring.io/security/cve-2026-59281/.

- Máximo 100 destinatarios por lote y ocho campos adicionales (1200 caracteres combinados por documento).
- Modelo DOCX hasta 5 MiB; PDF estático de una página. No se admiten macros, vínculos externos, revisiones pendientes ni marcadores en cuadros de texto/controles.
- Los datos adicionales no modifican el perfil global. Se conservan como instantáneas en cada documento.
- Las fuentes pueden sustituirse si no están instaladas. Revisar la muestra antes de emitir; los modelos particulares requieren su propia conformidad institucional.
- El convertidor usa una red Docker interna sin puertos publicados y sin salida a Internet; el ensayo nativo desde el host usa un puerto exclusivamente en loopback.
- Antes de desplegar: respaldo consistente cifrado de PostgreSQL, MinIO y configuración privada; preservar SMTP, claves, MFA, roles y túnel existentes. No limpiar datos del usuario.

## Commits de implementación

- `e86ece7`: contrato inicial.
- `6b3c9fc`: contrato Word y guía.
- `9f45a4f`: backend y migraciones.
- `dbb1c46`: frontend unificado.
- `7bb2aea`: convertidor, aislamiento y CI.

La revisión final del handoff y las comprobaciones de red se incorporan en un commit posterior de la misma rama. La referencia verificable del resultado es el HEAD del PR #20 y su posterior commit de integración.
