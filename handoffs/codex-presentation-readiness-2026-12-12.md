# Cierre de presentación - 12/12/2026

## Resumen y contratos

- Web y Android eliminan el resultado anterior al editar el código de verificación. La web cancela también las consultas y comparaciones pendientes; Android permite reintentar después de un error de red.
- Android exige coincidencia de archivo, firma íntegra, cobertura completa y firmante coincidente antes de mostrar una comprobación satisfactoria. Vigencia del certificado y condición de prueba se muestran por separado. Versión móvil `0.4.2+6`.
- Nuevo escenario Playwright: PFX efímero, contraseña incorrecta rechazada sin configuración parcial, importación, firma obligatoria, actividad/diploma, revisión, emisión, descarga del estudiante y comparación pública de PDF original/alterado. Claves temporales, organización y personas ficticias, trazas de credenciales desactivadas.
- Evaluador estadístico offline: holdout numérico con etiquetas 0/1, hashes, matriz de confusión y métricas; límites y privacidad de entrada. No aprueba, reentrena ni activa un modelo. Informe nuevo sin sobrescritura.
- Matriz contrastada con el PDF del propietario: `docs/PRESENTATION_READINESS.md`. Se conserva la emisión simple de dos modalidades, la identidad global y todos los límites multitenant.

Sin migraciones, nuevas APIs, permisos ni dependencias. No se incluyen claves, PFX privados, contraseñas ni datos reales.

## Archivos

`frontend/.../verify/verify.page.ts`, regresiones en `academic-cycle.spec.ts`; `mobile/.../verify/verify_page.dart`, `mobile/test/public_verification_test.dart`, versión en `mobile/pubspec.yaml`; `e2e/support/test-signer.mjs`, `e2e/tests/signing-import.spec.ts`; `ai-service/evaluate_academic.py`, sus pruebas y copia del evaluador en la imagen; documentación de integraciones y presentación.

## Verificación

Las regresiones locales de Android y el evaluador offline pasaron durante la implementación. La batería completa de frontend, Flutter, IA, backend y navegador se registra para el head final en la PR. Los recibos de servidor, APK y validaciones físicas se registran por separado: no tratar CI ni una página web responsiva como prueba de cámara de un teléfono real.

## Pendientes externos

La sesión AWS se renovó con el propietario mediante el acceso remoto. En la institución DEMO se comprobó la firma y emisión por ambas modalidades, descarga del estudiante, PDF original/alterado y selección/revocación de acceso compartido, conservando los documentos anteriores. Los recibos están fuera de Git.

La primera ejecución de navegador pasó el nuevo escenario PFX en escritorio y encontró el límite de inicios de sesión globales al repetirlo en móvil. Se reutiliza la sesión de bootstrap audit existente sin modificar ni elevar ese límite; la nueva prueba no cierra esa sesión compartida. La landing apunta a la APK 0.4.2, que se debe firmar/verificar y publicar antes de desplegar la web.

Informix necesita acceso/vista/TLS/permisos acordados con la universidad. La IA necesita datos autorizados, holdout independiente y aprobación humana. El teléfono no estaba conectado por ADB durante la revisión inicial: cámara y selector reales requieren participación del usuario.

Los hashes de código, resultados finales y despliegue se documentan en la PR de esta rama para evitar incluir secretos y recibos operativos en Git.
