# Integraciones avanzadas — 07/12/2026

Rama: `codex/pending-integrations`. Revisión: [PR #26](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/pull/26).

## Resumen

Se desarrollaron extensiones opcionales para anclaje EVM, archivo IPFS cifrado, exportación portable VC 2.0/JWS, consulta Informix de solo lectura, caché Redis aislada y análisis académico asistido. El flujo principal conserva actividad → estudiantes → generar automáticamente o adjuntar PDF individual → revisar y emitir. No se modifican contraseñas, MFA, datos existentes ni la compartición selectiva del estudiante. Ningún servicio opcional fue activado en AWS por estos cambios.

El contrato se documentó antes de implementar: `docs/PENDING_INTEGRATIONS_CONTRACT.md`. Configuración, activación y límites completos: `docs/ADVANCED_INTEGRATIONS.md`.

## Archivos modificados

- `backend/.../blockchain/`: adaptador de desarrollo condicional; cola, repositorio, procesador y trabajador EVM. La confirmación actualiza el identificador de transacción de la credencial solo después de comprobar la respuesta del firmante.
- `backend/.../integrations/`: configuración, transporte con límite de bytes y plazo total, archivo IPFS, JWS/JWKS, fuente JDBC, control de identidad actual, caché cifrada, reglas académicas y controladores.
- `backend/.../credential/Credential.java`: confirmación de anclaje ligada al hash emitido.
- `backend/.../security/`: límites públicos/privados para las nuevas operaciones; `audit/AuditAction.java`: acciones de archivo, exportación y consulta.
- `backend/.../platform/PlatformReadinessController.java`: inventario honesto de configuración blockchain, separado de confirmaciones por documento.
- `backend/pom.xml`: Redis, driver Informix y Netty 4.1.141 corregido. Las excepciones de avisos Spring preexistentes no se ampliaron.
- `backend/src/main/resources/application.yml`, `backend/src/test/resources/application.yml`: opciones deshabilitadas por defecto, tiempos Redis, sin repositorios Redis ni dependencia de Redis en readiness.
- `backend/src/main/resources/db/migration/V30__optional_credential_integrations.sql`.
- Pruebas backend: `AdvancedIntegrationsTests`, `AnchorProcessorTests`, `AcademicSourceAccessTests`, `AcademicSourceJdbcTests`, `InstitutionalCacheTests`, `IntegrationHttpTests`, `IpfsArchiveTests`, `PortableCredentialTests`.
- `blockchain-service/`: contrato Solidity, cliente Ethers, servicio privado de firma, bootstrap local, lockfile, imágenes Docker y pruebas contra Anvil real; errores de arranque no revelan claves.
- `ai-service/app/academic.py`, `app/main.py`, `train_academic.py`, `requirements-training.txt`, `tests/test_academic.py`.
- `frontend/.../credentials/credential-evidence.component.ts` y su spec; integración discreta en `activities/finished-certificates.component.*`.
- `compose.integrations.yml`, `.github/workflows/advanced-integrations.yml`, `.gitignore`, documentación y este handoff.

Para el listado exacto: `git diff --name-only 23083435fbf99c960f14f6574cce4185e49c39ef...codex/pending-integrations`.

## Migraciones

V30 agrega `blockchain_anchor_tasks` y `credential_ipfs_archives`, con referencias compuestas a `(credential.id, tenant_id)`. La tarea se inserta en la misma transacción de emisión y desaparece si esta revierte. No elimina ni modifica migraciones anteriores. No hay retroanclaje automático de credenciales antiguas. Revertir código exige dejar deshabilitadas las nuevas funciones; no borrar V30 ni sus datos.

## Endpoints

Todos los privados comprueban tenant en servidor y devuelven `no-store`.

| Método/ruta | Autorización y propósito |
| --- | --- |
| GET `/api/integrations/status` | CREDENTIAL_VIEW; configuración sin secretos |
| GET `/api/credentials/{id}/evidence` | CREDENTIAL_VIEW; anclaje y archivo |
| POST `/api/credentials/{id}/anchor` | CREDENTIAL_ISSUE; solicitud/reintento explícito |
| POST `/api/credentials/{id}/archive` | CREDENTIAL_CREATE; PDF emitido cifrado |
| GET `/api/credentials/{id}/archive` | CREDENTIAL_VIEW; recuperación con integridad |
| GET `/api/credentials/{id}/portable` | CREDENTIAL_VIEW; JWS de documento vigente |
| GET `/api/me/credentials/{id}/portable` | STUDENT; solo su documento vigente |
| POST `/api/credentials/{id}/academic-check` | CREDENTIAL_CREATE y consentimiento; alertas informativas |
| POST `/api/institution/students/{id}/academic-source` | STUDENT_VIEW; tenant institucional configurado, consentimiento e identidad vigente verificada por ese tenant |
| GET `/api/public/credentials/{code}/anchor` | Solo credenciales publicadas; sin información adicional del estudiante |
| GET `/api/public/portable/keys` | JWKS público; nunca clave privada |
| GET `/api/public/portable/status/{code}` | Estado actual del registro |
| POST `/api/public/portable/verify` | Firma local reconocida y estado del registro; no accede a URLs del archivo |

## Pruebas ejecutadas

- `mvnw test`: batería local; tres pruebas existentes sensibles a orden/tiempos en H2 fallaron en la primera ejecución y pasaron al repetir sus clases. La batería PostgreSQL remota pasó en la primera revisión funcional (281 pruebas, 0 fallos, 5 omisiones condicionales).
- Pruebas dirigidas posteriores: permisos y aislamiento de tenants, consentimiento, rollback real de outbox, identidad verificada para fuente externa, cifrado/alteración de archivo, concurrencia limitada, límite de respuesta y plazo de cuerpo HTTP, JWS alterado/revocado/suspendido y ausencia de registro. Pasaron localmente.
- `blockchain-service: npm test`: tres pruebas; EVM/Anvil real, emisor no autorizado, hash inmutable, reintento sin otra transacción, cadena equivocada, arranque sin revelar secretos y escritura de cartera fuera del repositorio. `npm audit --audit-level=high` pasó.
- Workflow de integraciones: Kubo real con recuperación byte a byte del PDF cifrado; Redis real con TTL, claves por tenant/revisión y contenido cifrado. Pasó en la revisión funcional y se repite para el cierre.
- `python -m unittest tests.test_academic -v` con Scikit-learn instalado: cinco pruebas, incluyendo igualdad numérica entre inferencia JSON y el modelo entrenado. No se genera un modelo operativo con los datos sintéticos de prueba.
- `python -m unittest discover -s tests -v`: pruebas del servicio IA; pruebas nativas adicionales se ejecutan en su imagen CI.
- Angular: compilación de aplicación/spec y build pasaron; ChromeHeadless remoto ejecutó 201 pruebas correctamente en la revisión funcional. Las tres nuevas pruebas de interfaz no añaden peticiones antes de abrir el desplegable.
- Vista compilada en Edge headless con API ficticia, 1440 px y 390 px: estados pendiente/confirmado, acciones y advertencias visibles; sin errores JS ni desbordamiento horizontal. Los archivos visuales quedan en `.local-backups/integrations-preview/`, fuera de Git.
- La PR ejecuta nuevamente toda la batería de PostgreSQL, Angular, IA, Android, documentos, CodeQL, dependencias e integraciones para el código final. Sus comprobaciones del head definitivo son la referencia para integrar; no se aceptan fallos de seguridad mediante nuevas excepciones.

## Riesgos y pendientes externos reales

1. UAGRM: acceso de lectura, TLS/VPN, vista acordada, permisos probados y autorización institucional; sin conexión ni snapshot oficial al emitir todavía.
2. IA antifraude: datos representativos autorizados y evaluación independiente. Las reglas y la detección de casos atípicos no prueban fraude; modelos sintéticos o no aprobados nunca generan alertas operativas.
3. Blockchain público: custodia/saldo, contrato auditado, límites de gas, red/RPC y vigilancia de reorganizaciones. El contrato local no es ERC-721/1155; no transfiere títulos.
4. IPFS/VC: claves persistentes y privadas, respaldo/restauración e interoperabilidad del método de estado. La firma VC es una atestación de la plataforma, no una firma legal acreditada de UAGRM. Antes de rotar VC hay que conservar/publicar las claves anteriores.
5. Redis es auxiliar y efímero; no autoriza ni retiene revocaciones. Informix necesita permisos reales GRANT SELECT; `setReadOnly` no los sustituye.
6. Activación y despliegue de estas extensiones aún deben hacerse de forma controlada, después de configurar sus servicios. El servidor existente no se cambió ni se crearon recursos de pago en esta tarea.

## Commits de implementación

- `18ea975`: contrato previo.
- `cd1e820`: evidencia, APIs, V30 y anclaje EVM.
- `a304c9b`: inferencia y entrenamiento académico offline.
- `23d5981`: controles de interfaz y workflow real de integraciones.
- **Código final: `2ce69f8f74058ede0c705a8443f360d47d5aeab2`**: dependencias corregidas, identidad/consentimiento, tiempos, memoria y diagnóstico criptográfico. El commit posterior de documentación añade este handoff; no cambia el código ejecutable.
