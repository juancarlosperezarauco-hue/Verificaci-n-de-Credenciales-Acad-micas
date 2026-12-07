# Adaptación asistida de modelos Word — 07/12/2026

El asistente acepta un DOCX ordinario sin marcadores previos. La institución elige los párrafos del título, cuerpo y estudiante, escribe las indicaciones y solicita una propuesta. Puede revisar y editar el resultado, abrir una muestra PDF real y guardar un modelo nuevo para emitir a sus estudiantes. La carga Word de la actividad y la biblioteca permiten pasar el archivo al asistente.

## Contrato, archivos y migraciones

Contrato aditivo documentado en [ASSISTANT_WORD_IMPORT.md](../docs/ASSISTANT_WORD_IMPORT.md). Cuatro endpoints multipart `POST /api/institution/templates/assistant/word/{inspect,suggest,preview,save}`, protegidos con `TEMPLATE_MANAGE`, tenant activo y huellas de archivo e identidad institucional. Sin migraciones ni cambios a los documentos emitidos.

- Backend: `WordImportDesigner`, `WordImportAssistant`, `WordImportAssistantController`, extensiones de `CertificateAssistantService` y separación de la validación estructural/plantilla en `WordCertificateModel`.
- Web: `word-import-panel.component`, asistente compartido y enlaces desde `activities.page`/`templates.page`.
- IA: contexto opcional acotado en `ai-service/app/certificates.py`; el Word y sus imágenes nunca se envían al proveedor. El uso del título/cuerpo original requiere una selección explícita del usuario.
- Pruebas: fixtures Word ficticios, conservación de propiedades e imágenes, validación de selección, privacidad, API/tenants, revisión Angular, contrato Python y conversión nativa con PDF de comparación. El job documents incluye el nuevo diseñador.

## Verificación local

Compilación Angular app/spec y build de producción aprobados. Pruebas unitarias de Word/diseñador/transporte aprobadas. Python: 18 pruebas, dos omitidas por depender de OCR nativo, que se ejecuta en CI. Docker local no estaba disponible: las pruebas con PostgreSQL y conversión LibreOffice se comprueban en CI; no se presentan como ejecutadas localmente. Los avisos CSS y NG8102 previos permanecen sin ampliar presupuestos.

Primera pasada de CI sobre `6399ba4`: backend 270 pruebas (tres conversiones condicionales cubiertas por documents), Angular 196/196, documentos 14/14 con LibreOffice, IA y seguridad aprobados. Los PDF original/adaptado se descargaron del artefacto, se renderizaron con Poppler y se inspeccionaron: una página, conservación de logo/encabezado/tabla y QR legible al pie, tanto con formato conservado como vertical. Prueba visual web con API simulada a 1440 y 390 px: transferencia de archivo, selección requerida, revisión y guardado explícito, modelo visible, sin desbordes ni errores de JavaScript. Se ajustaron las etiquetas accesibles de las listas y los presupuestos compartidos de peticiones; CI final y navegador real con Gemini se registrarán en el PR #24.

## Límites y operación

No se adapta texto incrustado en imágenes, WordArt, cuadros de texto o controles complejos. El usuario debe revisar los textos fijos que queden fuera de las zonas seleccionadas. No se agregan acreditaciones ni firmas ficticias. Conservar formato mantiene las propiedades originales; desactivarlo aplica orientación y fuente al título/cuerpo. La conversión bloquea modelos que no quepan en una página. El modo PDF individual sigue disponible.

Despliegue coordinado: primero IA, después backend y frontend. Los contratos JSON anteriores siguen siendo compatibles. Conservar configuración privada, documentos, datos, MFA y túnel. Publicación/commit final y comprobaciones remotas se registran en la descripción del PR después de ejecutarse.
