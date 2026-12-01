# Base de datos: aislamiento, consultas y privilegios

PostgreSQL 16 y Flyway V1–V23 se conservan íntegros. No se añade ni modifica una
migración y no se elimina información. Identidad estudiantil global separada de
trabajadores institucionales; tenant_id y claves compuestas mantienen pertenencia.
No se sustituye autorización por un filtro del frontend.

## Consultas e índices

Se elimina N+1 en RBAC y plataforma mediante lotes/joins, sin caché de permisos.
La prueba comparativa y sus presupuestos figuran en PERFORMANCE_BENCHMARKS.
La nueva búsqueda de organizaciones usa parámetros Criteria, escapa `%`, `_` y
`\`, limita tamaño y ordena por createdAt/id. El filtro de estado respeta tenants
antiguos sin registro de gobernanza. Se conservan listas antiguas para APK.

Índices existentes relevantes:

| Migración | Índice/clave | Uso |
|---|---|---|
| V11 | `idx_user_roles_tenant_user`, claves role_permissions | JOIN de permisos acotado a usuario/tenant |
| V11 | `idx_status_event_tenant(tenant_id,created_at)` | Último estado institucional por lote |
| V15/V17 | Sesiones por usuario/estudiante/expiración y revocación | Sesiones revocables y mantenimiento |
| V16 | Auditoría por tenant/fecha; outbox por vencimiento/lease | Listas paginadas y worker persistente |
| V18/V19/V21 | Revisión, solicitudes y disputas; unicidad parcial | Estados activos sin duplicación |
| V20 | Clave idempotente por tenant y reemplazo único | Emisión/reintentos seguros |
| V22 | Expediente por estudiante/fecha e informes por tenant | Paginación personal y reportes |
| V23 | Importaciones por tenant/fecha | Historial de cargas |

No se agregan índices especulativos. Las búsquedas contains no obtendrían un
beneficio general de un B-tree ordinario; pg_trgm o índices nuevos requieren
EXPLAIN (ANALYZE, BUFFERS) sobre datos sintéticos representativos y balance de
coste de escritura. No se afirma que ese análisis de planes se haya realizado.

OCR ya no retiene una transacción durante la llamada remota. Antes de registrar
el resultado se vuelven a comprobar documentos, estado y consentimiento. La outbox
mantiene correo asíncrono con leases/reintentos. No se mueven firma/emisión a una
cola nueva que altere su contrato sin una medición que lo exija.

## Conexiones y mínimo privilegio

Perfil comercial: Hikari máximo 10, mínimo 2, connectionTimeout 3 s, validation 1 s,
idle 10 min y maxLifetime 30 min. Son límites/configuración, no un benchmark de pool.
Considerar todas las réplicas y conexiones de Flyway respecto de max_connections;
no multiplicar réplicas sin medir saturación y reservar capacidad operativa.
JDBC comercial exige TLS verify-full. La demo interna de Compose se distingue
explícitamente de ese perfil.

La inspección inicial detectó privilegios administrativos. **Corregido en AWS
el 01/12/2026**: el backend usa credentials_app sin privilegios administrativos,
DDL, TEMP, propiedad o escritura en Flyway. Flyway usa credentials_migrator.
El perfil database-least-privilege valida la conexión también en la demo.
Ver PRIORITIES_DELIVERY_2026_12_01 y deploy/database/README.md.
El siguiente procedimiento se conserva como guía de operación:

Procedimiento de transición, sin contraseñas en Git/chat:

1. Respaldar y probar restauración antes del cambio. Identificar propietario de
   tablas, secuencias, schema y rol efectivo; no asumir nombres en SQL destructivo.
2. Crear un propietario/migrador sin SUPERUSER/CREATEROLE/CREATEDB y un login de
   aplicación sin privilegios administrativos ni pertenencia al propietario.
3. Conceder al runtime CONNECT, USAGE de schema, SELECT/INSERT/UPDATE/DELETE en
   tablas necesarias y USAGE/SELECT en secuencias. Revocar CREATE público cuando
   corresponda. Establecer default privileges del propietario para futuras migraciones.
4. Verificar que el runtime no es dueño de tablas/schema, no puede DDL y sí puede
   operar todos los módulos. Mantener flyway_schema_history bajo el migrador.
5. Configurar DB_USERNAME/PASSWORD y DB_MIGRATION_USERNAME/PASSWORD separados,
   proteger archivo/gestor de secretos y hacer un arranque controlado del perfil.
6. Probar lectura, escrituras, migraciones, outbox, archivos y rollback antes de
   retirar el acceso anterior. No ejecutar esa transición implícitamente en la demo.

No se proporciona una rotación automática con contraseñas en argumentos visibles
ni se traslada propiedad sin un inventario real. La validación unitaria de roles
no reemplaza ensayar la transición completa sobre una restauración PostgreSQL.
