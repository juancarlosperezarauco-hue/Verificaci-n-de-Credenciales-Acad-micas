# Recorrido institucional de certificados

La interfaz organiza la emisión en cinco pasos: actividad, certificado, estudiantes, revisión y preparación/emisión. Se conserva el contrato REST y el aislamiento multitenant existentes; no hay migraciones nuevas.

La actividad se registra primero con nombre, tipo y periodo. El certificado distingue el tipo de documento de la actividad y ofrece cuatro métodos excluyentes: diseño institucional/guardado, Word, IA o PDF terminado. Word e IA muestran sus instrucciones y controles únicamente al seleccionarlos. Los datos comunes y particulares son opcionales y se despliegan bajo demanda.

El último paso utiliza un panel reutilizado también por el seguimiento de certificados. El panel conserva carga individual, generación, firma, vista previa, emisión idempotente, consulta QR y revocación según permisos. No genera ni emite al entrar. La emisión desde esta interfaz exige abrir el PDF guardado y confirmar su revisión; el reconocimiento local se liga a la huella actual y se invalida al cambiar o firmar el archivo. Esta confirmación de interfaz no sustituye los controles del servidor ni constituye una revisión institucional persistida.

La biblioteca de diseños se abre en modo consulta. Crear diseño, Word e IA tienen editores independientes. El editor sencillo permite insertar campos con nombres legibles en la posición del cursor y revisar una muestra PDF. Las miniaturas son esquemas orientativos, no imágenes del PDF final. Las versiones y documentos emitidos permanecen intactos.

Componentes: página coordinadora, selector de método/diseño, resumen lateral y panel de documentos. Este último comparte las acciones entre emisión y seguimiento para mantener el mismo comportamiento y las mismas comprobaciones. La biblioteca tiene sus propias opciones y filtros. La navegación principal y las rutas anteriores se conservan.

Validación: compilación de aplicación y pruebas, recorridos de navegador sobre API real aislada (incluida generación Word, revisión y emisión), revisión visual con fixtures en escritorio/móvil y pruebas de permisos, reintentos, cambios de archivo y filtros. La APK no cambia de versión con este rediseño web.
