# Modelos Word y actividades

En **Actividades y certificados**, crea un curso, taller, capacitación u otra actividad. Selecciona el tipo de documento, su título y el modelo. Puedes utilizar el diseño institucional, una plantilla de texto o tu propio Word.

## Preparar un modelo

Descarga **Word de ejemplo**, adapta su diseño en Microsoft Word y guárdalo como `.docx`. Se admiten archivos de hasta 5 MiB, párrafos, tablas, imágenes incrustadas, encabezados y pies de página. Los cuadros de texto y controles de formulario no admiten marcadores. Desactiva el control de cambios y acepta o rechaza las revisiones antes de cargarlo.

| Marcador | Contenido |
| --- | --- |
| `{{studentName}}` | Nombre del estudiante; obligatorio |
| `{{institutionName}}` | Nombre de la institución |
| `{{programName}}` | Nombre de la actividad |
| `{{documentTitle}}` | Título del documento |
| `{{documentType}}` | Tipo seleccionado: Certificado, Diploma, Reconocimiento, Constancia o Título |
| `{{issueDate}}` | Fecha de preparación del documento |
| `{{verificationCode}}` | Código de verificación; obligatorio |
| `{{qrCode}}` | QR; obligatorio y en un párrafo propio |
| `{{additionalFields}}` | Bloque de datos adicionales opcionales |

Los marcadores pueden tener formato (fuente, color o negrita), incluso si Word los divide internamente entre segmentos. Para conservar imágenes y diseño, el sistema personaliza el Word y lo convierte mediante LibreOffice; no extrae su texto para reconstruir el certificado. Las fuentes no instaladas en el servidor pueden sustituirse. La vista previa permite comprobar nombres, acentos, imágenes, distribución y QR. El certificado debe caber en una página.

No se admiten macros, documentos vinculados, objetos incrustados, enlaces externos ni campos dinámicos. Convierte estos últimos a texto estático e incrusta las imágenes. Si agregas datos opcionales a la actividad o destinatarios, el Word debe incluir `{{additionalFields}}` para que no se omitan silenciosamente. Si no hay datos, se retira el párrafo del marcador.

## Preparar destinatarios y emitir

Selecciona hasta 100 estudiantes vinculados por lote o vincula una cuenta existente mediante su código. Agrega datos comunes y, opcionalmente, datos particulares. Un valor particular con la misma etiqueta reemplaza el común para esa persona. Estos datos pertenecen a la participación institucional; no cambian la identidad global del estudiante.

Revisa la muestra y prepara los borradores. En **Documentos**, filtra por actividad, genera los PDF definitivos, comprueba su contenido, firma cuando corresponda y emite. Una muestra no tiene validez. Preparar certificados no acredita automáticamente que el estudiante haya finalizado una actividad. Las versiones anteriores del modelo y los documentos emitidos se conservan.

## Operación

Combina el compose del entorno con `-f compose.documents.yml`. Este archivo añade un convertidor privado, sin puertos publicados, en una red interna sin salida a Internet. Tiene límites de memoria, CPU, procesos, tiempo y archivos temporales; procesa una conversión a la vez. El backend valida los DOCX y los PDF. El modelo original se almacena cifrado en MinIO y solo se descarga con autorización institucional.

Las migraciones V27 y V28 son aditivas. Mantienen los contratos anteriores para enlaces, solicitudes aprobadas y APK existentes. No requieren un proveedor externo ni notificaciones push.
