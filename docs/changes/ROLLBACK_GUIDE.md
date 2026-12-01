# Reversión y pendientes operativos

Esta auditoría no despliega ni cambia el esquema V1–V23. El servidor actual no
requiere rollback porque sigue en su versión previa. Para revisar código: comparar
la rama con b37f386. No usar reset --hard sobre cambios ajenos ni eliminar volúmenes.

Si posteriormente se autoriza desplegar:

1. Registrar SHA/imagen anterior y respaldo consistente con checksum; ensayar
   restauración de DB y objetos en un entorno separado.
2. Ante regresión, volver a las imágenes anteriores y esperar readiness. No se
   necesita rollback SQL por esta auditoría. No retirar migraciones existentes.
3. Conservar claves/certificados y objetos; no regenerar claves para «reparar» un
   arranque. Eliminar claves antiguas impediría descifrar datos existentes.
4. Si ya se separaron roles DB, mantener permisos mínimos compatibles y variables
   estándar SPRING_FLYWAY_USER/PASSWORD incluidas en Compose para versiones previas.
   No devolver SUPERUSER al runtime como estrategia habitual de reversión.
5. Revalidar login/MFA, tres contextos, aislamiento, lectura/archivo, emisión,
   firma/QR, reportes, outbox y APK. Los usuarios pueden necesitar iniciar sesión
   por el cambio de audiencia/idle. HTML no-cache permite obtener el build correcto.
6. Para retirar el código del repositorio, crear commits revert revisados de los
   commits de auditoría; no reescribir main ni sobrescribir trabajo posterior.

Pendientes que requieren intervención: transición real de roles DB, servicios
comerciales/PKI/correo, restauración externa, collector/RUM/alertas con presupuesto,
prueba sostenida con datos representativos, revisión de excepciones Spring antes
del 15/01/2027 y plan de herramientas Angular. Un despliegue de esta rama exige
revisar estos puntos, el informe de CI y autorización del propietario.
