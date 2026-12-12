# Integraciones avanzadas

Implementación incremental del documento `proyFinal.pdf`, sin cambiar el flujo de dos opciones para entregar certificados. Las extensiones se configuran por separado; todas quedan deshabilitadas por defecto. La nueva migración es **V30**. No se borran cuentas, certificados ni migraciones anteriores.

## Qué se puede ejecutar

| Componente | Implementación | Límite pendiente |
| --- | --- | --- |
| Blockchain | Contrato EVM no transferible, firmante separado, cola PostgreSQL, confirmaciones, reintento idempotente, estados consultables | Red pública, saldo, custodia y auditoría del contrato. Las pruebas usan Anvil real local, sin dinero |
| IPFS | PDF cifrado AES-256-GCM, pin en Kubo, recuperación con autenticidad y SHA-256, autorización por tenant | Activación, respaldo del volumen y de las claves, política de conservación |
| Redis | Caché cifrada y claves HMAC por tenant/estudiante/revisión, TTL de una hora como máximo, regreso al origen ante fallos | Activar junto con la fuente institucional; no almacena permisos ni revocaciones |
| Informix | JDBC real incluido, proyección SELECT fija y preparada, TLS, pool separado de dos conexiones, filas/tiempos limitados, consentimiento | Acceso autorizado de UAGRM, vista acordada con el DBA y prueba de permisos reales. No está conectado a Kárdex |
| Alertas académicas | Reglas explicables y servicio de inferencia IsolationForest con entrenamiento offline y modelo JSON acotado | Datos autorizados, entrenamiento representativo y validación. No hay modelo real entrenado ni se afirma detectar fraude con precisión medida |
| VC portable | JSON-LD VC 2.0 firmado RS256 (`vc+jwt`), JWKS, descarga privada del propietario/institución y comprobación del registro actual | Clave/URL persistentes y ensayo de interoperabilidad con el verificador receptor. No equivale a firma legal de la universidad |

## Blockchain local

Desde la raíz, usando los mismos archivos de entorno privados de tu entorno local:

```powershell
docker compose -f docker-compose.yml -f compose.integrations.yml --profile local-chain up -d --build local-chain
cd blockchain-service
npm ci --ignore-scripts
node deploy-local.mjs C:/ruta/privada/anchor.env
```

El bootstrap solo admite la cadena **31337**. Crea una cartera aleatoria, la financia mediante la función de prueba local de Anvil y despliega el contrato. Escribe la configuración con creación exclusiva y permisos de archivo privados en sistemas POSIX; en Windows se deben conservar las ACL de la carpeta privada. No imprime claves ni sobrescribe una configuración existente. Guarda el fichero fuera de Git.

Usa ese fichero adicional como `--env-file` para Compose, junto con el del proyecto. Establece `BLOCKCHAIN_ANCHOR_ENABLED=true` y arranca `local-chain`, `anchor-service` y backend con los perfiles correspondientes. `ANCHOR_SERVICE_TOKEN` debe ser el mismo en backend y firmante. Cadena y dirección del contrato deben coincidir. El backend nunca recibe la clave de la cartera.

La emisión crea una tarea en la misma transacción; el trabajador la procesa después. Tras 12 intentos fallidos, un emisor autorizado puede usar «Reintentar anclaje». Un error HTTP después de minar no duplica el anclaje: el servicio recupera el evento y su recibo. No se recorre automáticamente el historial antiguo; el emisor puede solicitar el anclaje de una credencial vigente.

El contrato conserva el primer hash y solo permite al emisor configurado anclar. No implementa ERC-721/1155 ni permite transferir diplomas: una prueba de integridad no debe transferir la titularidad académica. La vigencia, revocación, sustitución y suspensión se consultan siempre en el registro. Las confirmaciones son evidencia de inclusión al procesar el recibo, no vigilancia continua de reorganizaciones futuras.

Una red de pago exige `ALLOW_PAID_CHAIN=explicitly-authorized`, contrato previamente desplegado, RPC autorizado y una red de salida configurada para el firmante; la red `evidence` de este ensayo es interna. El operador debe gestionar también rotación/custodia de la cartera, límites de gas, monitorización de reorganizaciones y auditoría independiente antes de habilitar dinero real.

## IPFS y Redis privados

Configura claves **distintas** de 32 bytes en base64: `IPFS_ENCRYPTION_KEY`, `ACADEMIC_REDIS_ENCRYPTION_KEY`, `ACADEMIC_REDIS_HMAC_KEY`, además de una contraseña aleatoria `ACADEMIC_REDIS_PASSWORD`. No reutilices las claves de acceso JWT, MFA, SMTP ni firma PDF. Conserva un respaldo cifrado de las claves y del volumen IPFS. Sin la clave de archivo no se puede recuperar el PDF.

```powershell
docker compose -f docker-compose.yml -f compose.integrations.yml --profile evidence up -d academic-redis ipfs
```

Activa `IPFS_ARCHIVE_ENABLED=true` y/o `ACADEMIC_REDIS_ENABLED=true` en la configuración privada del backend y recrea solo los servicios afectados. IPFS se ejecuta **offline** y no publica puertos; recibe únicamente archivos cifrados. El CID no sale por las APIs públicas. MinIO continúa siendo el origen del PDF. Archivar es explícito, mediante «Evidencias y formato portable»; no cambia el documento ni su hash. El pin IPFS puede quedar huérfano si falla la transacción de registro: conserva y revisa inventarios antes de cualquier recolección; no borres pines automáticamente.

Redis no es un respaldo ni una fuente autorizada. La caída o corrupción de caché produce consulta al origen; la expiración nunca prolonga un consentimiento. La caché no se utiliza para almacenar el estado de revocación de credenciales. Para despliegues fuera de la red interna, exige TLS (`ACADEMIC_REDIS_TLS=true`), autenticación y controles de red.

## Fuente institucional Informix

El DBA debe conceder **solo SELECT** al usuario `trazabilidad_ro` sobre una vista con estas columnas:

```sql
-- Contrato de vista; el DBA lo adapta al esquema real. No ejecutar sobre una UAGRM desconocida.
country, document_type, document_number,
academic_code, program_name, academic_state, enrolled_on, completed_on
```

Configura `INFORMIX_ENABLED`, `INFORMIX_TENANT_ID`, `INFORMIX_URL`, `INFORMIX_USERNAME`, `INFORMIX_PASSWORD`, `INFORMIX_VIEW`. La URL debe ser `jdbc:informix-sqli:...;SSLCONNECTION=true`; instala también el truststore y la confianza TLS que indique el DBA. Mantén VPN y lista de IP permitidas. El driver incluido es `com.ibm.informix:jdbc:15.0.1.4`; revisa la licencia de IBM antes de redistribuirlo.

La vista admite nombres simples o `schema.vista`, nunca SQL recibido por API. La consulta enlaza país, tipo y número de documento con parámetros. Cada petición valida pertenencia del tenant, consentimiento actual e identidad vigente verificada por esa misma institución, incluso antes de leer caché. Declarar un CI en el perfil no basta para consultar registros oficiales. Las demás organizaciones no pueden usar el conector. Devuelve como máximo 100 filas y usa una espera de consulta de 5 segundos. Los tiempos de socket deben configurarse adicionalmente según el servidor/driver acordado.

`Connection.setReadOnly(true)` es una sugerencia JDBC: **Informix no la convierte en un control de permisos**. La garantía de solo lectura depende del GRANT SELECT y de probar que INSERT/UPDATE/DELETE fallan en la base real. La prueba automática usa una base ficticia H2 y permisos reales de esa base; no prueba permisos de UAGRM. Los resultados llevan fecha y son evidencia auxiliar; aún no hay snapshot institucional firmado y aprobado por UAGRM al emitir.

## Alertas e inferencia estadística

«Comprobar expediente» consulta las fechas y estado disponibles en la plataforma. La API permite contrastar además fecha del acta, calendario y listas de prerrequisitos declarados; esos valores no se confunden con datos oficiales del Kárdex. Las advertencias no bloquean ni emiten automáticamente.

Para entrenar, usa Python 3.12 en un entorno separado:

```bash
pip install -r requirements-training.txt fastapi==0.165.0
python train_academic.py features.csv /ruta/privada/model.json --dataset-kind institutional
```

El CSV debe tener exactamente `durationDays,delayDays,missingPrerequisites,outsideCalendarDays`, entre 100 y 100000 filas, sin datos personales y valores dentro de los límites del esquema. Necesita procedencia autorizada, evaluación independiente, comparación con casos normales y atípicos, análisis de errores y aprobación humana. Entrenar no acredita precisión ni aptitud operativa.

La API no carga pickle/joblib. Monta el modelo JSON como solo lectura en el servicio IA y configura `ACADEMIC_MODEL_FILE`, `ACADEMIC_MODEL_SHA256`. `ACADEMIC_MODEL_APPROVED=true` y `ACADEMIC_MODEL_VALIDATION_REF` solo se establecen después de una evaluación documentada. Los modelos sintéticos siempre devuelven `SYNTHETIC_MODEL` y nunca alertas operativas, aunque alguien active la bandera de aprobación. Un modelo institucional no aprobado devuelve `UNVALIDATED_MODEL`. La función de decisión es una puntuación de aislamiento, **no una probabilidad de fraude**.

Activa `ACADEMIC_ANOMALY_ENABLED=true` en backend cuando su URL/token IA y el modelo estén configurados. El fallo estadístico se muestra como no disponible y no suprime las reglas explicables. Esto no sustituye OCR de actas ni validación de correlatividades oficiales, todavía dependientes del contrato institucional.

### Evaluación offline con casos etiquetados

`evaluate_academic.py` compara el modelo ya entrenado con un CSV separado de validación: las cuatro columnas numéricas anteriores, seguidas de `reviewRequired` (`0` o `1`). Requiere entre 20 y 100000 filas con ambas clases. No acepta nombres, CI, otras columnas ni valores no finitos. La etiqueta indica necesidad de revisión por una inconsistencia; no prueba fraude.

```bash
python evaluate_academic.py /ruta/privada/model.json /ruta/privada/holdout.csv /ruta/privada/evaluation.json --model-sha256 HASH_DEL_MODELO --dataset-kind institutional
```

El informe conserva las huellas del modelo y dataset, matriz de confusión, precisión, exhaustividad, especificidad, tasa de falsos positivos y F1. Una métrica sin denominador se informa como `null`. No contiene filas originales, no cambia el umbral, no sobrescribe un informe previo ni activa el modelo. Datos o modelo sintéticos quedan marcados `SYNTHETIC_ONLY` y no justifican precisión real. La independencia del conjunto, su representatividad, los errores y la aprobación institucional deben comprobarlos responsables humanos antes de configurar la activación existente.

## Exportación VC 2.0

Genera y respalda un par RSA de al menos 3072 bits dedicado a VC, en PKCS8 privado y X509 público PEM. Configura en backend:

```text
PORTABLE_CREDENTIAL_ENABLED=true
PORTABLE_CREDENTIAL_ISSUER=https://tu-host-persistente/api/public/portable
PORTABLE_PRIVATE_KEY_FILE=/ruta/privada/private.pem
PORTABLE_PUBLIC_KEY_FILE=/ruta/privada/public.pem
```

En Docker se montan los dos ficheros como solo lectura, fuera del directorio servido por Nginx. No generes pares nuevos en cada arranque ni uses una dirección de prueba que cambie sin un plan de migración. No hay rotación automática: antes de rotar hay que implementar la conservación/publicación de las claves anteriores. La implementación inicial verifica el par actual; las exportaciones antiguas necesitan ese material público para ser verificables después de cambiar de clave.

La descarga contiene una atestación firmada por la **plataforma** del documento institucional registrado: nombre que figura en el certificado, institución, logro, tipo y hash del PDF. No incluye CI, correo, fecha de nacimiento ni acceso al perfil del estudiante. El estudiante descarga solamente su credencial; un trabajador necesita CREDENTIAL_VIEW en el tenant propietario. Solo se generan exportaciones de credenciales emitidas vigentes.

La clave pública está en `/api/public/portable/keys`. El JWS tiene `typ=vc+jwt`, `alg=RS256`, `kid` y un payload JSON-LD conforme al modelo VC 2.0. El tipo de estado `RegistryCredentialStatus` es una extensión de esta plataforma, no el estándar Bitstring Status List. Un receptor externo debe acordar ese método y la confianza en la clave/emisor. No se ha obtenido una certificación de conformidad W3C ni una acreditación universitaria por implementar el formato.

`POST /api/public/portable/verify` comprueba únicamente claves locales configuradas, firma, campos del registro y vigencia actual. No descarga claves o contextos de direcciones del documento. La comprobación es online: revocar/sustituir la credencial o suspender la institución invalida su uso en el registro sin modificar el JWS. Una firma íntegra por sí sola no garantiza vigencia actual ni identidad de quien presenta el archivo.

## Pruebas y operación

- Workflow principal: migración V30 sobre PostgreSQL, RBAC, API, Angular, APK, documentos, seguridad y E2E existentes.
- Workflow `advanced-integrations.yml`: EVM/Anvil real, autorización del contrato e idempotencia; Kubo real con PDF cifrado; Redis real con aislamiento y TTL; comparación numérica del JSON de inferencia contra Scikit-learn.
- Pruebas backend: aislamiento tenant, permisos, consentimiento, rollback de outbox, alteración/revocación de JWS, recibos incompatibles, cifrado e integridad de archivo, consultas preparadas y denegación de escrituras en base ficticia.

Antes de producción: ensayar respaldo/restauración de claves y volúmenes, revisar permisos de archivos, auditoría de contrato/custodia, verificar servicios con datos ficticios, probar interoperabilidad y obtener autorización institucional. La configuración booleana y `/health` no demuestran conectividad ni aceptación de un piloto. No se ha activado ninguno de estos servicios opcionales en AWS por añadir el código.

Referencias: [VC 2.0](https://www.w3.org/TR/vc-data-model-2.0/), [VC JOSE/COSE](https://www.w3.org/TR/vc-jose-cose/), [privacidad IPFS](https://docs.ipfs.tech/concepts/privacy-and-encryption/), [Kubo RPC](https://docs.ipfs.tech/reference/kubo/rpc/), [Informix y conexiones read-only](https://www.ibm.com/docs/en/informix-servers/14.10.0?topic=methods-unsupported-that-behave-differently).
