# Certificados individuales y asistente institucional — 04/12/2026

## Resultado

La actividad permite escoger generación mediante modelo o carga de certificados PDF terminados. En el segundo caso hay una fila y selector por estudiante, revisión del PDF guardado y reintento sin duplicar borradores. El archivo conserva su contenido y no puede regenerarse. La firma y emisión siguen el proceso autorizado existente en Documentos.

Gemini crea propuestas de modelos nuevos o adapta las zonas reconocibles de un Word existente. El usuario modifica texto, orientación y tipografía, abre una muestra PDF y guarda otra versión Word. No se emiten certificados automáticamente ni se sobrescriben versiones anteriores. El backend valida propiedad institucional, permisos, marcadores, identidad visual y conversión a una página. La respuesta real de Gemini se validó con una institución ficticia.

## Archivos

- `academic/ActivityCertificateService`, `ActivityDtos`, `ActivityIssuanceBatch` y `credential/Credential*`: modo, idempotencia y protección de archivos terminados.
- `template/CertificateAssistant*`, `InstitutionalWordDesigner` y `CredentialPdfService`: propuestas, diseño local, muestras y versiones.
- `frontend/src/app/features/activities/finished-certificates.component.*`, página de actividades y documentos: carga individual y continuidad del flujo.
- `frontend/src/app/features/templates/certificate-assistant.component.*` y página de modelos: propuesta editable, revisión y guardado explícito.
- `ai-service/app/certificates.py` y rutas FastAPI: Gemini estructurado, límites y errores sin detalles privados.
- `compose.gemini.yml`, `deploy/aws/gemini-options.sh` y scripts de inicio/cierre de la demostración: configuración opcional privada, sin claves en Git ni en el frontend.
- Pruebas de integración, modelos Word, Angular, Python, aislamiento de configuración y navegador; contrato en `docs/CERTIFICATE_DELIVERY_MODES.md`.

## Migración y API

V29 añade `delivery_mode` a credenciales y lotes: `GENERATED` por defecto y `ATTACHED` para archivos terminados. Las llamadas anteriores conservan su huella de idempotencia y los archivos históricos no se reclasifican. No se eliminó ninguna migración.

Preparar actividad admite `deliveryMode`; carga y descarga reutilizan `/api/credentials/{id}/document` y sus permisos actuales. El modo adjunto rechaza generación, plantilla y campos destinados a generación.

`/api/institution/templates/assistant`: `GET /status`, `POST /suggest`, `POST /preview`, `POST /save`, todos con `TEMPLATE_MANAGE` y tenant activo. Las rutas internas FastAPI requieren `X-Service-Token`. La clave del proveedor solo llega al contenedor privado de IA.

## Validación

- PostgreSQL 16: 12 pruebas focalizadas aprobadas, V1–V29 aplicadas y esquema validado.
- Word: 8 pruebas locales aprobadas, incluida conversión nativa horizontal/vertical con logo y firmante.
- Python: 17 pruebas, 15 aprobadas y 2 condicionales omitidas localmente; el trabajo CI ejecuta también OCR nativo.
- Angular: compilación de aplicación y pruebas; 184 pruebas aprobadas en el trabajo frontend de la ejecución 47374767878.
- Prueba real de Gemini: acceso y propuesta estructurada válidos con información ficticia. La clave no se registra ni se envía al navegador.
- Nuevos casos de Playwright: carga por destinatario, conservación de bytes, vista previa, ausencia de generación en adjuntos y proveedor no configurado. La batería completa es obligatoria antes de integrar; resultado final en PR #21.

## Límites

- Adjuntos: PDF estático real, hasta 10 MiB y 30 páginas según el validador existente. El código/QR de la plataforma se consulta por separado; no se dibuja dentro del PDF subido.
- Adaptación Word: requiere un título con `{{documentType}}` y un único cuerpo con `{{programName}}`, o las marcas de una versión asistida anterior. Mantiene el resto del diseño; logos y nombres estáticos del original deben revisarse. No se envía el archivo a Gemini.
- La IA recibe nombre/tipo/colores institucionales e instrucciones, sin identidades de estudiantes, expedientes, logos binarios, documentos o firmas. No deben escribirse datos de alumnos en las indicaciones.
- La configuración y cuota de Gemini condicionan su disponibilidad. No hay respuestas simuladas ni reintentos automáticos del proveedor. El contenido propuesto exige revisión humana.
- La APK publicada no cambia de versión con esta entrega. El contrato REST es aditivo y mantiene clientes anteriores.
- Continúan las excepciones temporales de dependencias documentadas previamente; esta entrega no declara esas bibliotecas corregidas.

## Commits e integración

Implementación: `8d118c65bdfe5758c8535b85b632df15ebebd3ab`. Corrección de seguimiento de revisión asíncrona: `4f66e90c9670d2eb5991dd9a6a4b0b3da6825dd4`.

Rama `codex/certificate-delivery-modes`, PR #21. Integrar únicamente cuando las comprobaciones completas aprueben. El despliegue requiere respaldo cifrado consistente, conservación de SMTP y configuración Gemini protegida, verificación de V29 y validación de salud y recursos privados.
