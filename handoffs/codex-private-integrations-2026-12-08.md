# Activación privada y verificación portable — 08/12/2026

## Cambio de código

Al activar VC se detectó que el filtro HTTP exigía sesión para `POST /api/public/portable/verify`, aunque el controlador está destinado a verificar un archivo presentado por cualquier receptor. Se autoriza **solo esa ruta POST** de consulta; permanecen los límites de tamaño/frecuencia, la validación criptográfica y la consulta de revocación. Exportar, archivar, emitir y administrar conservan autenticación y permisos de tenant.

Archivos: `backend/.../security/SecurityConfig.java` y `backend/src/test/java/bo/edu/uagrm/credenciales/PortablePublicVerificationTests.java`. No cambia el esquema, las dependencias, los contratos DTO ni la interfaz. La nueva prueba pasa por el filtro real y utiliza una credencial firmada: acceso anónimo, alteración rechazada, revocación comprobada, exportación/emisión privadas y rechazo de rutas POST públicas no declaradas. El código se valida mediante la PR y CI antes de reemplazar el backend.

Commit de implementación: `05991f9664f19ea81eb2faa54ee379c56d5d875c`. El commit posterior agrega este handoff.

## Configuración operativa

Sobre el EC2 existente se prepararon cuatro servicios privados: Kubo offline, Redis **7.4.12**, firmante EVM y Anvil **1.7.1**, cadena **31337**. No se crearon redes públicas de pago, nuevas instancias ni wallets con dinero real. Se conservan los límites de memoria de los servicios y la red Docker interna `evidence`.

La configuración privada está en `/etc/credenciales/integrations.env`, `/etc/credenciales/integration-keys/` y `/etc/credenciales/compose.integrations-runtime.yml`. **Nunca copiar estos archivos a Git ni mostrar sus valores.** El par RSA de VC es independiente de JWT, MFA, firma PDF y claves AES. El backend recibe el token del firmante, no la clave de la cartera. Los PEM se montan individualmente como solo lectura con permisos compatibles con el UID del backend.

El overlay privado incorpora Redis actualizado, montajes VC, límites de CPU y guardado periódico del estado Anvil con historial. La configuración original de correo, Gemini, PostgreSQL, JWT y MFA conserva sus hashes. El túnel Cloudflare y los contenedores de PostgreSQL, MinIO, correo, IA, conversión de documentos y frontend se mantienen.

## Evidencia operativa y recuperación

- Anclaje real de ensayo confirmado; el reintento devuelve la misma transacción y el recibo se conserva después de reiniciar el nodo local.
- IPFS recupera el PDF de ensayo byte a byte, con el mismo SHA-256. El contenido se cifra antes de almacenarse; el CID no se publica.
- La firma portable se comprobó también con WebCrypto/RSA, independientemente del backend. La comprobación pública del registro requiere la corrección HTTP de esta entrega.
- Redis respondió a PING autenticado. Su consumidor institucional sigue dependiendo de una conexión Informix autorizada; disponibilidad de caché no significa datos de UAGRM conectados.
- Se respaldaron las claves y los volúmenes privados con AES-256-GCM/CMS y el destinatario de recuperación existente. Una copia cifrada de las claves se verificó fuera del servidor, incluyendo descifrado autenticado y correspondencia del par RSA. No se publican rutas de claves ni contraseñas en esta entrega.
- Los recibos operativos y las pruebas de navegador se guardan en `.local-backups/aws-private/`, fuera de Git. La PR registra el resultado final del despliegue y de las pruebas anónimas posteriores.

## Despliegues posteriores

Antes de recrear el backend, conservar el overlay de integraciones, los dos `--env-file` privados nuevos y los montajes de claves, además de SMTP, Gemini, documentos y roles de base de datos. **Usar únicamente los archivos Compose base omitiría las integraciones.** No regenerar el par RSA ni la cartera al reiniciar o actualizar. Mantener el estado y las claves juntos en la recuperación; no ejecutar `down -v`.

Los certificados antiguos no se anclan ni archivan en lote automáticamente. La prueba funcional utiliza únicamente la institución y las credenciales identificadas como DEMO. El estudiante y la institución conservan sus datos, los bytes de los PDF, sus estados y sus accesos.

## Pendientes externos

Informix/UAGRM continúa deshabilitado hasta contar con acceso autorizado, vista acordada y permisos SELECT comprobados. El modelo estadístico antifraude continúa sin aprobación ni entrenamiento con datos reales. La blockchain local es un entorno de ensayo, no una red pública independiente ni una acreditación legal de la universidad. La URL del emisor VC usa el túnel de demostración actual; cualquier cambio de URL/clave necesita un plan de continuidad e interoperabilidad.
