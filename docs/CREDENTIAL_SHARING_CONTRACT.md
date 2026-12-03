# Selección de credenciales y QR compartido — 03/12/2026

Alcance confirmado por el usuario: el estudiante selecciona certificados emitidos de su expediente global, con filtros por institución/año/tipo y selección de todos los resultados. Genera un QR para esa selección exacta. El destinatario consulta/verifica únicamente esos documentos; no accede al perfil, CI, evidencias de identidad ni edición. No se crea un rol de empresa ni un tenant nuevo. Se implementa en API, web y APK.

## Selección y vigencia

- La selección se guarda como IDs concretos, no como una consulta dinámica. Las credenciales recibidas después no se agregan a un QR existente.
- Se permiten documentos publicados `ISSUED` y `REVOKED` del propio estudiante global; los revocados conservan su estado visible. Se excluyen borradores y documentos de otros titulares.
- Hasta 200 documentos por QR y 20 enlaces activos por estudiante. La selección de todos los resultados resuelve el filtro en el servidor y rechaza resultados mayores al límite sin truncarlos silenciosamente.
- El estudiante puede identificar sus enlaces con un nombre privado, opcionalmente establecer vencimiento, consultar la selección y dejar de compartir. Sin vencimiento es una opción explícita de la interfaz.
- El estado institucional y de revocación se consulta en cada acceso. Reemplazos o antecesores no seleccionados no se agregan ni se enlazan automáticamente.

## Acceso público acotado

- Token aleatorio de 256 bits, con hash SHA-256 y separación de propósito; no se guardan tokens en texto plano. Se devuelve una sola vez al crear o renovar un QR. Renovar invalida el QR anterior y conserva la selección.
- Enlace web `/shared-credentials#token=…`: el token viaja en el fragmento y no se envía en el GET de la página. Los endpoints públicos reciben la prueba en cuerpo POST o campo multipart; no se colocan secretos en query strings.
- Respuestas `no-store`, página `noindex`, sin indexación por estudiante, CI, correo o nombre. Conocer el UUID de una selección no otorga acceso.
- El DTO público contiene únicamente datos propios de cada credencial seleccionada: nombre que figura en el documento, institución, tipo, título, fechas, estado, código, logo público y señal de firma registrada/de prueba. No incluye perfil, contacto, matrícula, notas, IDs de estudiante ni enlaces a credenciales ajenas a la selección.
- Los PDFs se autorizan por pertenencia a esa selección y mantienen sus bytes originales. La validación de archivo y firma es distinta de consultar el registro; las firmas de prueba conservan su advertencia.
- Enlaces desconocidos, vencidos o revocados y documentos fuera de selección responden con el mismo error público. Desactivar la cuenta revoca los enlaces. Se añaden límites de frecuencia y auditoría de creación/renovación/revocación sin registrar tokens.

## Contratos API

- GET `/api/me/credential-shares`: enlaces propios paginados.
- POST `/api/me/credential-shares/selection`: `{institutionId?,year?,type?}` → candidatos propios del filtro, hasta 200.
- POST `/api/me/credential-shares`: `{label,credentialIds,expiresInDays?}` → identificador, token y vencimiento; lista exacta e inmutable.
- GET `/api/me/credential-shares/{id}`: selección propia y estados actuales, sin token.
- POST `/api/me/credential-shares/{id}/rotate`: nuevo token para la misma selección, invalidando el anterior.
- DELETE `/api/me/credential-shares/{id}`: revocar, idempotente para su titular.
- POST `/api/public/credential-shares/view`: `{token}` → vista acotada.
- POST `/api/public/credential-shares/documents/{credentialId}`: `{token}` → PDF autorizado.
- POST `/api/public/credential-shares/check-document/{credentialId}`: multipart `token` y `file` → integridad/firma del archivo seleccionado.

La autorización privada deriva del principal STUDENT global. Nunca acepta un studentId o tenantId elegido por el cliente. V26 añade dos tablas nuevas para enlaces e ítems, sin modificar migraciones anteriores.

## Web y Android

«Compartir mis credenciales» desde perfil/expediente y menú de estudiante: filtros, casillas, selección global acotada, revisión, QR, copiar/compartir enlace, guardar imagen, enlaces previos y revocación. Las páginas públicas reciben enlace/QR y permiten consulta y descarga/comprobación por documento.

El escáner Android distingue QR individual y QR de selección. Solo extrae la prueba y consulta el servidor ya configurado; ningún QR cambia el servidor ni recibe el JWT de otro origen. La actualización Android mantiene el paquete y certificado de firma existentes y se publica como una nueva versión antes de cambiar el enlace de descarga.

## Validación

Pruebas de selección exacta entre dos instituciones, aislamiento entre estudiantes/tenants, borradores, filtros/paginación, duplicados/límites, vencimiento/revocación/rotación, cuenta desactivada, descargas fuera de selección, reemplazos no seleccionados y ausencia de datos del perfil. Pruebas web/Android y recorrido real de escaneo. Se conserva y completa el trabajo del cierre 1–5 en la misma rama, con resultados humanos separados de pruebas automáticas.
