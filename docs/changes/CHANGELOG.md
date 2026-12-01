# Cambios de la auditoría integral

Base b37f386, rama codex/integral-audit. Lista exacta versionada en
[AUDIT_FILES.txt](AUDIT_FILES.txt); `git diff b37f386 --name-status` reproduce el
inventario. No se borraron archivos funcionales ni migraciones.

| Grupo | Archivos principales | Motivo y beneficio comprobado |
|---|---|---|
| Identidad/sesión | JwtService, SessionRegistry, JwtAuthenticationFilter, auth.interceptor/guard | Audiencia/idle y límite de envío de bearer; pruebas negativas |
| Entrada/coste | JsonBodyLimitFilter, OperationalRateLimitFilter, SecurityConfig | 128 KiB JSON, cuotas usuario/tenant, Actuator protegido |
| Archivos/OCR | InstitutionFiles, InstitutionService, ImageWorkBudget, IdentityImages, IdentityAnalysisService | Contenido real, logos 512 px, decode acotado, consentimiento revalidado |
| Consultas | Repositorios/servicios RBAC, PlatformService, TenantRepository, StatusEventRepository | N+1 reducido y paginación de servidor |
| Interfaz | organization.api/models, platform-organizations TS/HTML, skeleton, organization-team | Dedupe por token, debounce/cancelación, loading accesible |
| Entrega web | nginx.conf, frontend Dockerfiles, package.json, compress-static | Assets gzip/immutable, HTML revalidable, API privada sin caché |
| Producción | ProductionConfiguration, ProductionDatabaseRole, application-production, compose.production, env.example | Credenciales DB/Flyway distintas, guard y pool acotado |
| Bibliotecas | backend/pom.xml, ai requirements/main | Parches y SDK Gemini cargado solo cuando se usa |
| CI/reproducción | verify.yml, audit-dependencies/secrets, check-container, load-audit, measure-public-web | SBOM/avisos, secretos acotados, contenedores y mediciones |
| Pruebas | Nuevos tests y fixtures de PDF real | Seguridad/regresión/mediciones con datos ficticios |
| Documentación | audit/security/performance/database/infrastructure/monitoring/testing/changes | Evidencias, contratos, pendientes y reversión |

Las versiones y justificación de cada dependencia están en SECURITY_REPORT.
No se eliminaron paquetes utilizados para simular menor bundle. Nginx se actualizó
en ambos modos de build; el código de APK no se modifica en esta auditoría.

Beneficios esperados aún no demostrados: menor latencia SQL en PostgreSQL bajo
carga, comportamiento sostenido con muchos tenants y mínimo privilegio desplegado.
No se mezclan con las reducciones de consultas/bytes medidas.

El commit final de entrega se identifica por el head de la PR de esta rama y por
su historial Git; no se inserta un SHA autorreferente dentro del propio commit.
