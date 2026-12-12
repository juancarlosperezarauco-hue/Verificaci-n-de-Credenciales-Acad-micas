# Ver y descargar diplomas en Android — 12/12/2026

La APK 0.4.3+7 añade vista previa con páginas y zoom, separada de guardar PDF, para el titular, institución emisora autorizada y destinatarios del QR seleccionado por el estudiante. Se mantiene privada la descarga del QR individual. Contrato: [MOBILE_PDF_CONTRACT](../docs/MOBILE_PDF_CONTRACT.md).

Archivos: `mobile/lib/shared/pdf_preview.dart`, `documents.dart`; páginas de verificación, expediente, credenciales institucionales y selección compartida; `mobile/platform/android/PdfPreview.kt`, `MainActivity.kt`; `scripts/setup-mobile.ps1`; versión móvil y enlace de la landing; regresiones en `mobile/test/pdf_preview_test.dart`.

No hay migraciones, endpoints HTTP, permisos ni dependencias nuevas. La vista usa el parser de Android con límites, archivo temporal privado y limpieza. Descargar comprueba de nuevo la autorización. Se cierra la vista al cambiar de cuenta; una copia ya guardada no puede revocarse remotamente.

Análisis y pruebas Flutter se ejecutan localmente y en CI; compilación Kotlin/release en CI. El hash final, resultados, firma del APK, publicación y recibo del despliegue se registran en la PR. La web debe publicarse después de verificar y publicar el APK firmado con la clave existente. Debe comprobarse la nueva vista y guardado en el teléfono físico del propietario; no dar esa prueba por aprobada con mocks.
