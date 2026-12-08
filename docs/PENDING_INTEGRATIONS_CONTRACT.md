# Integraciones avanzadas: contrato incremental

Estas extensiones son opcionales y conservan la emisión con dos modalidades, la identidad global del estudiante y los permisos existentes. No constituyen una aceptación del piloto de la UAGRM.

## Blockchain

`BlockchainAnchorPort` conserva su firma. En modo deshabilitado continúa el adaptador de desarrollo. En modo habilitado, emitir inserta una tarea en la misma transacción PostgreSQL: no llama a la red. Un trabajador publica exclusivamente un identificador opaco y el SHA-256 del PDF en un contrato EVM. `PENDING` no significa confirmado. La confirmación exige recibo exitoso, cadena, contrato y hash coincidentes; los reintentos son idempotentes. La revocación sigue siendo autoritativa en PostgreSQL y debe consultarse siempre; el anclaje solo demuestra integridad y existencia. No se crean tokens transferibles de identidad.

La red local es para ensayos sin dinero real. Red pública, custodia de la cartera, saldo y contrato auditado requieren configuración externa. El servicio firmante nunca recibe nombres, CI, correos ni documentos. No se expone su RPC al navegador.

## Archivo IPFS

Archivo secundario explícito de PDF emitido, cifrado AES-256-GCM con contexto tenant/credencial/hash. MinIO continúa siendo el almacenamiento principal. CID, clave e IV no se publican. Solo el tenant propietario puede archivar o recuperar. La recuperación comprueba autenticidad y SHA-256. El despliegue de prueba usa Kubo aislado sin bootstrap público; nunca se envía un PDF personal sin cifrar a IPFS.

## Datos institucionales y Redis

Conector JDBC separado de PostgreSQL, exclusivamente SELECT sobre una vista acordada, parámetros preparados, usuario de solo lectura, TLS, tiempos y filas limitados. Solo el tenant institucional configurado puede consultar estudiantes vinculados que mantienen el consentimiento. No se adivina el esquema real del Kárdex. El SQL y el driver Informix se suministran por configuración del operador. Las pruebas usan un esquema ficticio.

Redis es una caché opcional de estas consultas (máximo una hora), no de revocaciones ni autorizaciones. Claves HMAC por tenant/estudiante; respuestas cifradas; caída de caché vuelve al origen. Cada acceso vuelve a comprobar consentimiento. Un resultado externo es evidencia auxiliar con fecha, no una credencial emitida.

## Alertas académicas

Primer motor explicable de reglas: fechas incoherentes, fuera de calendario y prerrequisitos declarados incompletos. Distingue evidencia proporcionada por el operador de datos institucionales. No decide fraude ni emite automáticamente; no ofrece porcentajes de precisión inventados. El entrenamiento y evaluación del modelo estadístico requieren un conjunto autorizado y etiquetado. El OCR de identidad y Gemini para diseño se conservan separados.

## Credencial portable

Exportación privada de documentos emitidos en JSON-LD VC Data Model 2.0; firma JWS RS256 `application/vc+jwt` siguiendo VC JOSE/COSE. Clave específica para VC, distinta de JWT de acceso y de firma PDF, suministrada mediante fichero privado. La plataforma firma su atestación del registro institucional; no afirma que la clave sea una firma legal de la universidad. Claves públicas mediante JWKS, emisor explícito, sin CI/correo/fecha de nacimiento. La comprobación valida firma y el registro actual, incluyendo revocación, sustitución y suspensión. No se aceptan URLs arbitrarias de claves ni se descarga contexto durante la comprobación. JSON-LD sin firma se identifica como datos, no como credencial criptográficamente verificable. Rotar claves requiere conservar las claves de verificación anteriores; no se rota automáticamente.

## API aditiva

- `GET /api/integrations/status`: configuración, nunca claves.
- `GET /api/credentials/{id}/evidence`: estado de anclaje y archivo; propietario, CREDENTIAL_VIEW.
- `POST /api/credentials/{id}/anchor`: solicitar o reintentar un anclaje; CREDENTIAL_ISSUE.
- `POST /api/credentials/{id}/archive`: archivo cifrado; CREDENTIAL_CREATE.
- `GET /api/credentials/{id}/archive`: PDF validado; CREDENTIAL_VIEW.
- `GET /api/credentials/{id}/portable`: exportación firmada; CREDENTIAL_VIEW.
- `GET /api/me/credentials/{id}/portable`: exportación del propio estudiante; STUDENT, documento emitido vigente.
- `POST /api/credentials/{id}/academic-check`: alertas explicables; CREDENTIAL_CREATE.
- `POST /api/institution/students/{id}/academic-source`: consulta de solo lectura; STUDENT_VIEW, consentimiento vigente.
- `GET /api/public/credentials/{code}/anchor`: estado de integridad, sin datos adicionales.
- `GET /api/public/portable/keys`: JWKS público.
- `POST /api/public/portable/verify`: verificación de un JWS, sin registrar su contenido.

Todos los recursos privados comprueban tenant en el servidor. Los estudiantes conservan acceso a sus propios documentos y la compartición selectiva existente; estas APIs no abren un perfil público. Respuestas privadas y verificaciones dinámicas usan `Cache-Control: no-store`.

## Evidencia necesaria antes de declarar terminación

Pruebas de aislamiento, consentimiento, caída/reintento, manipulación criptográfica, revocación y red EVM real local. Conexión Informix real, modelo antifraude entrenado, persistencia/respaldo de nuevos servicios y operación de red pública quedan explícitamente pendientes hasta disponer de infraestructura y datos autorizados.

Referencias: [VC 2.0](https://www.w3.org/TR/vc-data-model-2.0/), [VC JOSE/COSE](https://www.w3.org/TR/vc-jose-cose/), [privacidad IPFS](https://docs.ipfs.tech/concepts/privacy-and-encryption/), [Kubo RPC](https://docs.ipfs.tech/reference/kubo/rpc/).
