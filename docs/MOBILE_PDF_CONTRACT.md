# Vista y descarga de diplomas en Android

## Acceso

La verificación individual pública continúa mostrando los datos del registro, sin publicar su PDF. «Ver diploma» y «Descargar PDF» usan los permisos existentes:

| Persona | Endpoint de lectura del PDF |
| --- | --- |
| Estudiante titular autenticado | `GET /api/me/credentials/{id}/document` |
| Institución emisora, con `CREDENTIAL_VIEW` y tenant habilitado | `GET /api/credentials/{id}/document` |
| Persona con selección compartida por el estudiante | `POST /api/public/credential-shares/documents/{id}`, cuerpo `{token}` |

El backend comprueba titularidad, tenant o selección vigente. No existe una excepción de descarga para el superadministrador. La vista pública individual orienta a utilizar el QR de selección compartida. No se navega al servidor de una URL escaneada ni se envían tokens a visores externos.

## Experiencia y canal nativo

Android `0.4.3+7` incorpora vista previa en la verificación individual autorizada, expediente del estudiante, credenciales institucionales y selección compartida. Permite cambiar de página y ampliar. Descargar es una acción separada que vuelve a solicitar el archivo al backend; no exporta los bytes de una vista previa almacenada. Cancelar el selector no se anuncia como descarga completada.

El canal existente `bo.edu.uagrm.credentials/documents` añade `openPdfPreview({bytes}) → {handle,pages}`, `renderPdfPage({handle,page}) → bytes JPEG` y `closePdfPreview({handle})`. Un identificador opaco vincula cada operación al único documento abierto. `savePdf` conserva el selector de destino Android.

El PDF se limita a 11 MiB y 30 páginas, con cabecera PDF y validación mediante el parser nativo. El parser trabaja en una cola fuera del hilo de interfaz. Solo se abre una página a la vez: hasta 1600 × 2000 píxeles, 3,2 millones de píxeles y 8 MiB de salida. El archivo temporal se guarda en la caché privada de la app; se cierra/elimina al salir o cambiar la cuenta, y se recupera la limpieza después de una terminación del proceso. La caché de imagen Flutter se descarta al cambiar de página o cerrar.

La descarga vuelve a validar el permiso o QR. Si se rechaza, se elimina también la vista temporal. La revocación impide nuevas solicitudes, pero no puede retirar un PDF que una persona ya guardó ni lo que ya pudo observar. No se promete revocación remota de copias descargadas.

## Verificación

Pruebas Flutter: navegación, permisos y rutas, rechazo de cuenta ajena, QR revocado al descargar, cambio de cuenta durante lectura, archivo inválido, reintento, cancelación del guardado y limpieza del documento nativo simulado. CI compila el código Kotlin y la APK. La representación real con `PdfRenderer` y el selector de guardado requieren además probar la nueva APK en un teléfono: las pruebas simuladas no sustituyen esa comprobación.

Sin migraciones, APIs HTTP nuevas, permisos nuevos, dependencias adicionales ni modificación de las claves de firma existentes.
