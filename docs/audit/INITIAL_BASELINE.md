# Estado inicial de la auditoría integral

Inicio: 30/11/2026 (America/La_Paz). Base: main b37f386954b7a3eb24b60d08d9f2e4f1d2814322.
Rama aislada: codex/integral-audit. Árbol inicial limpio. No se modifica el
servidor desplegado como parte de esta fase de diagnóstico.

## Arquitectura e inventario

Monolito modular Java 21/Spring Boot 3.5.16 con Spring Security/JWT, JPA/Hibernate,
Flyway V1–V23 y PostgreSQL 16. Angular 20/TypeScript 5.8/RxJS con rutas lazy,
Tailwind 4, CDK, Chart.js, QR y ZXing. Python/FastAPI para OCR privado y Gemini
opcional. Almacenamiento MinIO. Flutter 3.50/Dart 3.14, APK nativa 0.2.0+2.

Módulos: autenticación y MFA; sesiones/rotación de claves; cuentas estudiantiles
globales y consentimientos; perfil/CI/evidencia cifrada/disputas; organizaciones
y gobernanza; roles/permisos/equipo; programas/matrículas/importación CSV;
solicitudes con revisión/aprobación separadas; plantillas; generación, firma CMS,
emisión, reemplazo y revocación; verificación pública; expediente; estadísticas y
reportes PDF/Excel; notificaciones; outbox de correo; OCR; mantenimiento y
respaldos; aplicación Android. Blockchain es un puerto de demostración, no una
integración de red real. Pagos, suscripciones comerciales y WebSockets no forman
parte de los módulos implementados.

Datos compartidos con tenant_id y claves compuestas; SUPER_ADMIN global, cuentas
institucionales y STUDENT global separado. Permisos recargados por petición,
sesiones persistidas, comprobación de estado institucional y filtros por tenant.
Se conserva este diseño; no se aplica el documento descartado de HRCore.

AWS actual: una EC2 propia con Compose, PostgreSQL/MinIO privados y túnel HTTPS
de demostración. Existe otro perfil comercial estricto con JDBC verify-full,
SMTP autenticado y firma de demostración desactivada. No se confunden ambos.

## Hallazgos iniciales por inspección (antes de corregir)

| ID | Observación comprobada en código | Prioridad |
|---|---|---|
| SEC-01 | auth.interceptor.ts añade el bearer a toda URL de HttpClient, incluidas URLs externas y consultas públicas. La capacidad de filtración se probará sin enviar un token real. | Alta preventiva |
| SEC-02 | JWT verifica algoritmo/firma/issuer/exp, pero no emite ni exige audiencia. | Media, endurecimiento |
| SEC-03 | Sesiones revocables con expiración absoluta; no hay límite de inactividad. | Media, endurecimiento |
| PERF-01 | AccessService recorre asignaciones y ejecuta dos consultas por rol. AccessManagementService consulta asignaciones por cada usuario y permisos por rol. | Alta de rendimiento, medir SQL |
| PERF-02 | PlatformService.list carga todas las instituciones y consulta estado e historial por cada una. La interfaz pagina sobre el arreglo completo. | Alta de rendimiento, medir SQL |
| PERF-03 | /api/access/me se solicita desde shell, login y guards sin deduplicación de solicitudes simultáneas. | Media |
| PERF-04 | Nginx no configura gzip ni caché explícita de assets con hash; el HTML no tiene política de revalidación explícita. | Media |
| UX-01 | Las tablas administrativas usan texto de carga sin esqueleto reutilizable. | Baja |

Estos hallazgos no implican una explotación observada ni certifican ausencia de
otros problemas. No se asigna CVSS sin un escenario de explotación suficiente.

## Línea base de dependencias y operación

- npm audit frontend: 10 avisos moderados, 0 altos y 0 críticos; el detalle y
  la separación runtime/desarrollo se conservan en las evidencias.
- npm audit e2e: 0 avisos informados.
- Maven dependency:tree de runtime: ejecutado correctamente; el escaneo de
  vulnerabilidades se realiza sobre las versiones resueltas, no solo el POM.
- Docker Desktop está detenido. Las pruebas PostgreSQL, contenedores y carga
  se ejecutarán en un entorno aislado, sin atacar la demostración AWS.
- No se han medido aún p75 RUM/INP real, capacidad de 50–1000 usuarios ni carga
  prolongada. Ninguno de esos valores se tratará como resultado alcanzado.

Las métricas iniciales de consultas SQL, bundles, red y navegación se registrarán
con sus condiciones y tamaños de muestra en performance/PERFORMANCE_BENCHMARKS.md.
Las evidencias privadas brutas se guardan fuera de Git en .local-backups.
