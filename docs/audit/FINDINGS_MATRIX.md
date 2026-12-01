# Matriz de hallazgos

La gravedad expresa prioridad contextual de esta revisión, sin CVSS inventado.
«Corregido y verificado» se refiere al código y prueba indicada; no significa que
la corrección esté desplegada. Evidencias completas y limitaciones en los informes
de seguridad, rendimiento y pruebas enlazados desde el informe maestro.

| ID | Hallazgo e impacto | Gravedad | Archivo principal | Solución | Evidencia | Estado |
|---|---|---|---|---|---|---|
| SEC-01 | Bearer añadido a URLs externas/públicas; posibilidad de divulgación por futuras llamadas HttpClient | ALTO | `frontend/src/app/core/auth.interceptor.ts` | Solo API privada del mismo origen | `auth.interceptor.spec.ts`, tokens ficticios | Corregido y verificado |
| SEC-02 | JWT sin audiencia explícita | MEDIO | `security/JwtService.java` | Emitir y exigir audiencia, issuer, firma y tiempo | `JwtAudienceTests`, `KeyRotationTests` | Corregido y verificado |
| SEC-03 | Sesiones sin caducidad por inactividad | MEDIO | `security/SessionRegistry.java` | Inactividad 30 min, revocación y MFA en una lectura | `SessionIdleTests` | Corregido y verificado |
| SEC-04 | JSON general sin límite propio antes del parseo | MEDIO | `security/JsonBodyLimitFilter.java` | 128 KiB incluso chunked, 413, multipart intacto | `JsonBodyLimitTests` | Corregido y verificado |
| SEC-05 | Operaciones costosas sin presupuesto por tenant | MEDIO | `security/OperationalRateLimitFilter.java` | Límite distribuido de usuario y tenant, 429 | `OperationalRateLimitTests` | Corregido y verificado |
| SEC-06 | Validación institucional basada en MIME declarado | ALTO | `tenant/InstitutionFiles.java` | Decodificar imágenes y PDF estático; nombres seguros | `InstitutionFilesTests`, `CredentialFlowIntegrationTests` | Corregido y verificado |
| SEC-07 | Rol PostgreSQL de la demo con superusuario/CREATEROLE/CREATEDB | ALTO | `security/ProductionDatabaseRole.java`, servidor | Guard de producción y Flyway separado preparados | Consulta AWS de solo lectura; tests del guard | Parcialmente corregido: servidor pendiente |
| SEC-08 | Avisos en dependencias Java/Python | ALTO según aviso/proveedor | `backend/pom.xml`, `ai-service/requirements.txt` | Parches compatibles y escaneo de transitivas | OSV final, pruebas Java/Python | Parcialmente corregido: dos excepciones condicionales Spring |
| SEC-09 | Arquitectura no usa SSE fragmentos ni XSLT afectados por dos avisos Spring | INFORMATIVO | `config/dependency-advisory-exceptions.json` | Excepción con fecha y prueba arquitectónica | `RestArchitectureTests`, vencimiento 15/01/2027 | No aplicable a funciones actuales; revisión pendiente |
| SEC-10 | Herramientas Angular con diez avisos npm moderados | MEDIO | `frontend/package-lock.json` | Producción auditada aparte; actualización mayor por planificar | npm producción 0; completo 10 moderados | Pendiente |
| SEC-11 | Posibles secretos históricos | INFORMATIVO | Historial Git | Escaneo acotado de cuatro patrones sin imprimir coincidencias | 1203 blobs iniciales, 0 coincidencias | No aplicable: sin coincidencias dentro del alcance |
| SEC-12 | Superficie Actuator futura | BAJO | `security/SecurityConfig.java` | Endpoints distintos de health requieren SUPER_ADMIN | Prueba institucional denegada | Corregido y verificado |
| SEC-13 | CI detectó avisos crítico/alto en cross-spawn y engine.io de desarrollo | CRÍTICO/ALTO del proveedor | `frontend/package-lock.json` | Actualizar a 7.1.2 y 6.6.13 en rangos compatibles | npm posterior solo 10 moderados; CI registra regresión | Corregido y verificado |
| SEC-14 | Base IA con libxml2 crítico y bases de contenedor con paquetes vulnerables | CRÍTICO/ALTO del escáner | Dockerfiles IA/frontend | Alpine 3.24 oficial, actualizar paquetes, conservar OCR | OCR nativo y escaneo posterior en TEST_RESULTS | Corregido y verificado; aviso vendorizado en SEC-15 |
| SAST-01 | Regla CodeQL: CSRF desactivado, puntuación 8.8 | ALTO de la regla; contexto revisado | `security/SecurityConfig.java` | Mantener Bearer stateless; reabrir antes de introducir cookies de autenticación | Código de filtros, CORS y documentación del modelo; SARIF visible | No aplicable al modelo actual |
| SEC-15 | Trivy identifica setuptools 70.3.0 del SBOM de pip | ALTO bruto del escáner | `ai-service/tests/test_vendor_security.py` | Probar que solo existe pkg_resources y falta el módulo vulnerable; conservar aviso | VENDORED_PACKAGE_REVIEW y prueba dentro de imagen | No aplicable al subconjunto comprobado; ver resultado CI |
| SEC-16 | Access log tradicional puede incluir parámetros de búsqueda y códigos | MEDIO | `frontend/nginx.conf` | JSON sin URL/query/IP/credenciales y probe con canary ficticio | `audit-frontend-logs.py` en CI | Corregido y verificado en CI |
| PERF-01 | Roles/usuarios/permisos disparan N+1 | ALTO | `rbac/AccessManagementService.java`, `AccessService.java` | Consultas por lote y JOIN con tenant | `AccessQueryBudgetTests`, 10/9/18 → 2/2/2 | Corregido y verificado |
| PERF-02 | Listado global completo y 2 consultas adicionales por institución | ALTO | `platform/PlatformService.java` | Lotes y endpoint paginado; compatibilidad APK | 17 → 3 consultas; pruebas RBAC/paginación | Corregido y verificado |
| PERF-03 | Solicitudes simultáneas repetidas de permisos | MEDIO | `organization/organization.api.ts` | Compartir solo petición en vuelo por token | 3 suscriptores → 1 HTTP; nueva llamada vuelve a consultar | Corregido y verificado |
| PERF-04 | Assets sin gzip/caché explícitos | MEDIO | `frontend/nginx.conf`, `compress-static.mjs` | Gzip estático, immutable solo con hash, HTML revalidable | Build y laboratorio; ver CI para Nginx | Corregido y verificado |
| PERF-05 | Búsqueda local sobre arreglo completo | MEDIO | `platform-organizations.page.ts` | Servidor, 300 ms debounce, cancelación, 10 filas | Prueba Angular de filtros/tiempo | Corregido y verificado |
| PERF-06 | OCR mantiene transacción durante llamada remota | MEDIO | `identityreview/IdentityAnalysisService.java` | Llamada fuera de transacción; revalidar consentimiento al guardar | `IdentityAnalysisConsistencyTests` | Corregido y verificado |
| PERF-07 | Logos grandes y decodificación de imágenes simultánea sin presupuesto común | MEDIO | `tenant/InstitutionFiles.java`, `shared/ImageWorkBudget.java` | 512 px, metadatos eliminados, trabajo concurrente acotado | 1200×400 → 512×171, prueba WebP y lease | Corregido y verificado |
| UX-01 | Carga sin esqueleto reutilizable | BAJO | `shared/skeleton.component.ts` | OnPush, ARIA status, reducido movimiento, filas acotadas | Angular build/tests | Corregido y verificado |
| OPS-01 | Sin RUM p75/INP, collector ni alertas desplegadas | MEDIO | `docs/monitoring/OBSERVABILITY_GUIDE.md` | Guía y SLOs preparados, sin infraestructura adicional | Inspección/configuración | Pendiente |
| OPS-02 | Escalabilidad sostenida no demostrada | MEDIO | `scripts/load-audit.mjs` | Carga ficticia limitada a 10 clientes | Resultado real de CI en TEST_RESULTS | Parcialmente corregido; capacidad sostenida pendiente |

Los archivos Java de esta tabla se encuentran bajo
`backend/src/main/java/bo/edu/uagrm/credenciales/`. Las pruebas correspondientes
están bajo `backend/src/test/java/bo/edu/uagrm/credenciales/`.
