# Preparación y entrega de certificados

La actividad conserva un único flujo institucional. Al preparar documentos, la institución puede generar certificados desde un modelo o adjuntar los PDF ya terminados, uno por cada estudiante seleccionado. La asistencia de IA para crear y adaptar modelos pertenece al flujo de generación, nunca al de archivos terminados.

## Archivos terminados por estudiante

- Seleccionar `ATTACHED` al preparar la actividad. Cada destinatario seleccionado tiene su propio selector de archivo, nombre, estado de carga y revisión. Los PDF se guardan en borrador y se emiten mediante una acción posterior autorizada.
- Un PDF real de hasta 10 MiB por destinatario, conforme al validador existente. No se regenera su contenido, no se aplican modelos ni se insertan campos o QR dentro del archivo. La plataforma entrega su código/QR de verificación por separado. La firma digital institucional, si corresponde, sigue el proceso existente.
- Se reutilizan la API de carga, el cifrado, la comprobación de integridad, los permisos y la vinculación global del estudiante. El modo adjunto impide generar automáticamente otro PDF para ese documento.
- Los fallos de un archivo pueden reintentarse sin duplicar estudiantes ni credenciales. Repetir la misma carga de un adjunto no invalida su estado ni crea otra copia cuando el contenido coincide.
- El modo del lote y de los documentos se conserva. `GENERATED` es el valor por defecto para llamadas anteriores; su huella de idempotencia conserva la serialización previa. V29 es aditiva y no reclasifica ni modifica documentos históricos.
- Un lote adjunto no admite plantillas ni campos adicionales de generación: los datos personales ya deben figurar correctamente dentro del PDF. La revisión permite comprobar la correspondencia entre estudiante y archivo antes de emitir.

## Asistencia de IA para modelos

Se prevén dos operaciones: crear un modelo institucional nuevo y adaptar una versión existente. Ambas generan una propuesta editable y una muestra; guardar otra versión requiere una acción del usuario y nunca emite credenciales automáticamente.

El contexto institucional se obtiene en el servidor a partir del tenant autenticado: nombre, tipo, logo, colores y firmantes. No se consultan expedientes, archivos de identidad, contraseñas ni datos personales de estudiantes para diseñar un modelo. Los PDF terminados del modo adjunto no se envían a la IA.

El proveedor real requiere configuración privada. Si no está configurado, se informa que la IA no está disponible; no se presentan reglas estáticas como respuestas de IA. Los contratos y límites específicos del asistente se documentarán antes de incorporarlo.
