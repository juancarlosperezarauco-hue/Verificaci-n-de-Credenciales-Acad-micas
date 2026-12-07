# Adaptación asistida de Word adjunto

## Contrato aditivo

Se conservan los endpoints JSON existentes del asistente y las plantillas ya guardadas. No hay migraciones. Los nuevos endpoints bajo `/api/institution/templates/assistant/word` requieren `TEMPLATE_MANAGE` y tenant activo:

- `POST /inspect`: multipart `file` DOCX, máximo 5 MiB. Devuelve `sourceHash`, nombre, orientación, tipografía orientativa y párrafos seleccionables `{index,text}`. No persiste archivos ni llama a Gemini. Se admite la ausencia de marcadores automáticos, manteniendo las demás restricciones de seguridad del importador Word.
- `POST /suggest`: multipart `file` y parte JSON `request`: `{credentialType,instructions,selection,preserveFormat,useSelectedText}`. `selection` contiene índices distintos para `heading`, `body`, `studentName` y, opcionalmente, `institutionName` e `issueDate`. Devuelve `{draft,sourceHash,selection,preserveFormat}`. El nombre se convierte en campo automático; código, QR, fecha y datos adicionales se completan donde ya existan o se añaden al pie del modelo.
- `POST /preview`: multipart `file` y JSON `request` con la propuesta anterior. Comprueba la huella del Word, tenant y opciones, adapta una copia y devuelve la muestra PDF sin guardar.
- `POST /save`: mismo contenido que preview; exige conversión y validación de la muestra antes de crear una plantilla Word nueva (201). No sobrescribe el archivo original ni emite certificados.

`draft` conserva el contrato previo. Cambiar archivo, zonas, texto o estilo invalida la revisión local. Se mantienen validación de propuestas, protección multitenant, límites de archivo, bloqueo de componentes activos, límites de conversión y autorización del servidor.

## Formato y datos enviados

Con `preserveFormat=true` se conservan tamaño y orientación de página, propiedades de párrafos y runs, tablas, imágenes y áreas fuera de las seleccionadas. Cambia únicamente el texto de las zonas señaladas y los campos automáticos que falten. Con false se aplica la orientación y tipografía sugeridas al título/cuerpo, manteniendo el resto del documento. No se aceptan como zonas editables párrafos con imágenes, cuadros de texto o estructuras complejas; si no hay texto utilizable, se explica la limitación.

Gemini recibe los datos institucionales y las indicaciones, junto con pistas acotadas de formato. El Word completo, las imágenes y el párrafo del estudiante no se envían al proveedor. Únicamente si el usuario activa `useSelectedText` se envían el título y el cuerpo seleccionados como contexto no confiable, con el nombre seleccionado y patrones de contacto/identificación omitidos. La interfaz muestra esta decisión antes de solicitar la propuesta. No se registran archivos, prompts, propuestas o claves en logs.

## Interfaz

El asistente permite elegir «Adaptar un Word desde mi equipo», adjuntar el archivo y señalar las zonas. Las pantallas de carga Word ofrecen transferir el archivo elegido al asistente sin guardarlo primero. La muestra se revisa antes de habilitar guardar y el modelo creado se selecciona en la actividad. Se explica el rechazo del archivo junto a la carga y se mantiene la opción de PDF terminado para documentos ya personalizados.
