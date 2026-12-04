# Actividades y certificados

La institución crea una actividad (curso, taller, capacitación u otra), elige el documento (certificado, diploma, reconocimiento, constancia o título), agrega sus destinatarios y revisa los documentos antes de emitirlos. Es un único módulo institucional. Los datos adicionales son opcionales y configurables, sin campos escolares obligatorios.

## Compatibilidad y alcance

- Reutilizar programas y expedientes existentes para representar actividad y participación. Vincular cuentas globales de estudiantes, sin crear identidades duplicadas ni modificar su perfil personal desde otra institución.
- Integrar actividades, participantes, plantillas e importación como vistas del módulo. Conservar enlaces anteriores y los contratos existentes para la APK, solicitudes aprobadas y documentos históricos.
- Mantener permisos por acción, aislamiento entre instituciones, firma, idempotencia de emisión, QR y revocación. No incorporar notificaciones push.
- La revisión del PDF precede a la emisión. Crear participantes no certifica automáticamente aprobación ni finalización académica.

## Datos adicionales

- Etiqueta y valor de texto opcionales, comunes para la actividad o particulares de cada destinatario; se agregan mediante una acción explícita. Un formulario sin datos adicionales es válido.
- Límites de cantidad y longitud, etiquetas únicas y texto seguro. Los campos vacíos se omiten, sin dejar espacios en el PDF.
- Los valores quedan asociados a la participación institucional y se copian al documento al crear su borrador. El PDF emitido conserva su contenido aunque luego cambien los datos de la actividad o del participante.
- Los datos adicionales no se incorporan al perfil público ni a la respuesta de verificación; aparecen únicamente dentro del documento que la institución prepara y el estudiante decide compartir.

## Contratos nuevos previstos

- API institucional de actividades: listado, creación, destinatarios, vista previa y preparación de borradores por lote.
- Cada lote usa una clave de operación y una huella de su contenido para repetir una petición sin duplicar documentos ni aceptar contenidos diferentes con la misma clave.
- Referencias compuestas y validación de titular/institución para impedir que una actividad, participante, plantilla o documento pertenezca a otra organización.
- Migración aditiva posterior a V26, sin reescribir migraciones ni modificar certificados emitidos.

## Comprobación

## Modelos Word

- Cada versión puede contener un archivo DOCX privado de hasta 5 MiB. Cargar otro archivo crea una versión nueva; nunca reemplaza la utilizada por documentos anteriores. Se conserva el diseño del Word mediante conversión a PDF, con vista previa obligatoria antes de emitir.
- Marcadores admitidos: `{{studentName}}`, `{{institutionName}}`, `{{programName}}`, `{{documentTitle}}`, `{{documentType}}`, `{{issueDate}}`, `{{verificationCode}}`, `{{additionalFields}}` y `{{qrCode}}`. `documentType` contiene el tipo seleccionado en español (certificado, diploma, reconocimiento, constancia o título), separado del título y de la actividad. Nombre, código y QR son obligatorios; el QR ocupa su propio párrafo. Los datos adicionales se insertan únicamente si se incluye su marcador.
- Se admiten párrafos, tablas, encabezados y pies; los marcadores pueden estar divididos entre segmentos de texto. Se rechazan archivos con macros, objetos incrustados, campos dinámicos o referencias externas. Los cuadros de texto con marcadores se rechazan con explicación para evitar omitir datos.
- El backend personaliza el DOCX y lo entrega a un convertidor LibreOffice privado, sin puertos públicos ni acceso de salida a Internet, con una conversión simultánea, tiempo y tamaño limitados. El PDF resultante debe ser estático y de una página. Fuentes no instaladas pueden sustituirse: la institución debe comprobar la muestra.
- Nuevos endpoints: `POST /api/institution/templates/word` (multipart: archivo, nombre, tipo y versión anterior opcional), `GET /api/institution/templates/{id}/word` y `GET /api/institution/templates/word/example`. Permisos TEMPLATE_MANAGE y TEMPLATE_VIEW, respectivamente. El listado incluye formato y nombre del archivo, nunca claves internas de almacenamiento.
- Migración V28 aditiva para vincular el modelo cifrado; la limpieza de archivos respeta esa referencia. Las plantillas de texto y los contratos anteriores siguen disponibles.

Pruebas de datos opcionales, separación entre actividad y documento, destinatarios globales, aislamiento, permisos, repetición de lotes, PDF con y sin campos y conservación de documentos anteriores. Validación de la navegación unificada y del recorrido completo en web.
