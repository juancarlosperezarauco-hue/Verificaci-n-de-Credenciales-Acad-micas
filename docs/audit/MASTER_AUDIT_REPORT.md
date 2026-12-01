# Auditoría integral de credenciales académicas

Evaluación iniciada el 30/11/2026, cerrada con las comprobaciones indicadas el
01/12/2026 (America/La_Paz). Base: `b37f386954b7a3eb24b60d08d9f2e4f1d2814322`.
Rama: `codex/integral-audit`. La [línea base](INITIAL_BASELINE.md) precede a las
modificaciones. No se ha desplegado esta auditoría en AWS ni creado infraestructura.

## Resultado ejecutivo

Se corrigieron límites del token en el navegador, validación real de archivos,
consultas N+1 y solicitudes duplicadas. Se incorporaron audiencia JWT, expiración
por inactividad, presupuestos para operaciones costosas, JSON acotado, paginación
del listado global, compresión y caché de recursos versionados. El monolito modular,
la identidad estudiantil global, los permisos y Flyway V1–V23 se conservan.

Pruebas locales: backend 184 ejecutadas, 0 fallos/errores, 1 omitida; Angular 127
aprobadas; Python 12 ejecutadas, 2 omitidas en el entorno local. En CI aprobaron
376 pruebas de las suites principales, incluidos los 184 casos PostgreSQL sin
omisiones, OCR nativo, Android y navegador. Builds y controles de seguridad
completados; el resultado y alcance de cada comprobación se registra en
[TEST_RESULTS](../testing/TEST_RESULTS.md).

Resultados medidos: permisos efectivos de 18 a 2 consultas; listado institucional
de 17 a 3; usuarios de 10 a 2; roles de 9 a 2. En el mismo build público, gzip redujo
la transferencia sintética de 523.314 a 172.211 bytes. Esto no demuestra capacidad
para cientos de usuarios ni mejora de latencia SQL equivalente al ahorro de consultas.

La demo AWS sigue utilizando un usuario PostgreSQL administrativo. El perfil
comercial ahora exige roles separados y rechaza privilegios elevados, pero la
transición del servidor requiere una intervención coordinada y un despliegue
autorizado. Dos avisos de Spring MVC tienen excepciones condicionadas a funciones
no utilizadas, con vencimiento; diez avisos npm moderados permanecen en herramientas
de desarrollo. No se certifica ausencia universal de vulnerabilidades.

## Alcance y evidencias

| Tema solicitado | Resultado y ubicación |
|---|---|
| Arquitectura, inventario y módulos | [INITIAL_BASELINE](INITIAL_BASELINE.md), sin reconstrucción de RBAC ni de estudiantes globales |
| Seguridad, autenticación, secretos y archivos | [SECURITY_REPORT](../security/SECURITY_REPORT.md), [matriz](FINDINGS_MATRIX.md) |
| Frontend, red, skeleton, imágenes, búsquedas, caché | [PERFORMANCE_BENCHMARKS](../performance/PERFORMANCE_BENCHMARKS.md) |
| Backend, SQL, índices, conexiones, transacciones | [DATABASE_REVIEW](../database/DATABASE_REVIEW.md) |
| Infraestructura, coste, escalabilidad y despliegue | [OPERATIONS](../infrastructure/OPERATIONS.md) |
| Métricas, trazabilidad, actividad y alertas | [OBSERVABILITY_GUIDE](../monitoring/OBSERVABILITY_GUIDE.md) |
| Pruebas, carga, móvil, regresión y limitaciones | [TEST_RESULTS](../testing/TEST_RESULTS.md) |
| Archivos, dependencias y reversión | [CHANGELOG](../changes/CHANGELOG.md), [ROLLBACK_GUIDE](../changes/ROLLBACK_GUIDE.md) |

Los resultados numéricos sin datos personales también se conservan en
[MEASURED_EVIDENCE.json](MEASURED_EVIDENCE.json).
La validación integral está en [CI_EVIDENCE.json](CI_EVIDENCE.json); el estado
funcional y sus dependencias externas en [COMPLETION_STATUS](../COMPLETION_STATUS.md).
Las evidencias brutas locales están en `.local-backups/audit-2026-11-30/`, excluidas
de Git. Las evidencias de CI se publican como artefactos sin fixtures, contraseñas
ni tokens. Los informes versionados contienen únicamente resultados agregados.
Los escáneres envían coordenadas públicas de paquetes a OSV; no envían código ni
datos académicos. Los tests utilizan instituciones y cuentas ficticias.

## Contratos compartidos

- Nuevo `GET /api/platform/organizations/page?page=0&size=10&q=&status=ACTIVE`,
  exclusivo de SUPER_ADMIN. `size`: 1–50; `q`: hasta 100 caracteres. Respuesta:
  `{items,total,page,size,counts:{total,active,pendingReview}}`. `counts` es global;
  `total` corresponde al filtro. Se conserva el endpoint de lista para la APK.
- Los JWT nuevos incluyen `aud=academic-credentials-api`. Tras desplegar, los
  tokens antiguos sin audiencia dejan de aceptarse: será necesario iniciar sesión.
- `SESSION_IDLE_MINUTES=30` por defecto, entre 1 y 1440; se conserva vencimiento
  absoluto y revocación. No hay caché temporal de permisos entre peticiones.
- Logos PNG/JPEG/WebP reales, máximo 2 MB, normalizados a PNG de hasta 512 píxeles.
  Evidencia institucional: imágenes PNG/JPEG o PDF estático de hasta 30 páginas,
  máximo 10 MB. La interfaz informa el límite. No se admiten PDF con acciones activas.
- JSON general máximo 128 KiB, incluyendo transferencia fragmentada; los límites
  multipart existentes siguen aplicándose. Un exceso devuelve HTTP 413.
- Exportación: 10 operaciones/usuario y 30/tenant por minuto; OCR: 10/30;
  generación y firma: 15/60. HTTP 429 incluye `Retry-After`. Solo las peticiones
  autorizadas consumen los presupuestos institucionales.
- Producción exige `DB_MIGRATION_USERNAME` y `DB_MIGRATION_PASSWORD`, distintos
  del usuario de aplicación. Consultar el procedimiento operativo antes de activar
  ese perfil. No se han cambiado contraseñas ni permisos de la base existente.

## Pendientes de aceptación

1. Mínimo privilegio aplicado posteriormente en AWS; ensayo con roles separados
   aprobado. Resta recuperación en otro host. Ver PRIORITIES_DELIVERY_2026_12_01.
2. Resolver/revisar las excepciones Spring antes del 15/01/2027 y planificar Angular
   con pruebas de compatibilidad, sin forzar versiones mayores para silenciar avisos.
3. Completar una prueba sostenida representativa de tenants, archivos, OCR y emisiones;
   no extrapolar la prueba breve de lectura a 50, 100, 500 o 1000 usuarios.
4. Configurar servicios reales de correo/firma, restauración externa y operación
   comercial. La demo universitaria no representa estos servicios.
5. Incorporar recolector/alertas y RUM con consentimiento si se habilita operación
   real. No se han contratado ni creado servicios para ello.
6. Unificación HTTP 401/403 implementada posteriormente para servidor/web/Android.
   Resta validar el cliente actualizado en un teléfono físico; ver la entrega posterior.

No se añadieron SSR, virtualización, Redis, balanceadores ni colas externas sin una
medición que los justifique. La paginación de 10 filas evita necesitar virtualización
en el listado intervenido; la outbox persistente existente mantiene el correo fuera
de la petición. Blockchain real, pagos y WebSockets no están implementados y no se
presentan como auditados funcionalmente.
