# Emisión académica simple — 07/12/2026

La actividad y el tipo de documento se definen primero, se registran sus estudiantes y al final se elige entre generar el certificado genérico automáticamente o adjuntar el PDF terminado de cada destinatario. Se retiran del recorrido las guías, los cinco pasos y los editores/catálogos Word e IA. Los servicios y diseños anteriores permanecen disponibles para compatibilidad.

El formato genérico incluye institución, estudiante, actividad, fecha, QR y datos adicionales opcionales. La generación por estudiante es secuencial, conserva archivos ya generados y deja borradores recuperables si falla una conversión. Al recibir 429 deja de enviar conversiones de ese lote; los pendientes pueden reintentarse con los límites normales. No se emite ningún documento sin su revisión y confirmación.

Contrato aditivo en [SIMPLE_CERTIFICATE_ISSUANCE.md](../docs/SIMPLE_CERTIFICATE_ISSUANCE.md): registro de participantes con consentimiento y aislamiento por organización, sin credenciales durante la matrícula. Reutiliza AcademicRecord, sin migraciones. El registro no duplica identidades ni elimina matrículas anteriores. Los documentos anteriores y su contenido se conservan.

Archivos: ActivityCertificateController/Service/Dtos, CredentialPdfService, OperationalRateLimitFilter, ActivitiesApi/Page y su selector de entrega, FinishedCertificatesComponent (guía opcional) y pruebas Angular/API/Playwright. El selector contiene únicamente GENERATED y ATTACHED. El módulo no consulta ni envía plantillas al generar nuevos documentos.

Validación y commit final: se registran en la descripción del PR tras completar compilación, pruebas, revisión visual e instalación. Se preservan los controles de permisos, consentimiento, idempotencia, límites de generación y los datos de AWS.
