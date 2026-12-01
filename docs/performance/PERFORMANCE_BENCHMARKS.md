# Rendimiento: mediciones y alcance

No hay porcentajes globales de «software más rápido». Cada comparación conserva
la carga, entorno y métrica correspondientes.

## SQL antes/después

Prueba `AccessQueryBudgetTests`, Hibernate statistics, H2 local, fixture idéntico:
9 usuarios, 8 roles, 8 organizaciones. Se limpian estadísticas entre operaciones.
Antes: base b37f386; después: código de esta auditoría. Son llamadas de servicio;
no incluye SQL de seed, autenticación ni filtros HTTP.

| ID | Operación | Inicial | Solución | Final | Menos consultas | Evidencia | Estado |
|---|---|---|---|---|---|---|---|
| PERF-01a | Listar usuarios | 10 | Lote de asignaciones | 2 | 80,0% | queries-before/after.json | Corregido y verificado |
| PERF-01b | Listar roles | 9 | Lote de permisos | 2 | 77,8% | Mismo fixture | Corregido y verificado |
| PERF-01c | Permisos efectivos | 18 | JOIN por usuario/tenant | 2 | 88,9% | Mismo fixture | Corregido y verificado |
| PERF-02 | Listar organizaciones (API compatible) | 17 | Gobernanza/historial por lote | 3 | 82,4% | Mismo fixture | Corregido y verificado |

Son conteos de sentencias, no latencias PostgreSQL ni ahorro de CPU medido. El test
impone presupuestos para detectar regresiones y también se ejecuta con PostgreSQL
en CI. El endpoint nuevo paginado tiene consultas adicionales de conteo agregado:
no se le atribuye falsamente el presupuesto exacto de la lista compatible.

## Navegador y entrega estática

Build Angular de producción: 64 archivos JS/CSS, **1.112.973 bytes brutos → 367.248
bytes gzip** en la primera medición (67,0% menos); el último build local tras
actualizar herramientas produjo 367.257 bytes. Incluye chunks iniciales y lazy;
no es el payload inicial. Ambos tamaños y su alcance están conservados como evidencia.
Sin dependencias nuevas de compresión: se usa zlib del build y gzip_static de Nginx.

Laboratorio `measure-public-web.mjs`: Chrome headless instalado, mismo build actual,
cache fría, CPU ×4, latencia 150 ms, descarga 200.000 bytes/s, subida 64.000 bytes/s.
Una muestra por viewport y variante; incluye assets y sus overheads de transferencia.
Se aísla únicamente el efecto gzip. No es Lighthouse, RUM p75 ni prueba estadística.

| Viewport | Variante | LCP ms | FCP ms | CLS | TTFB ms | Transferencia | Peticiones |
|---|---|---|---|---|---|---|---|
| Escritorio 1440×1000 | Sin gzip | 4056 | 3408 | 0,065 | 155 | 523.314 B | 18 |
| Escritorio 1440×1000 | Gzip | 2172 | 1804 | 0,065 | 153 | 172.211 B | 18 |
| Móvil viewport 360×800 | Sin gzip | 3796 | 3144 | 0,07625 | 152 | 523.314 B | 18 |
| Móvil viewport 360×800 | Gzip | 2236 | 1668 | 0,07625 | 152 | 172.211 B | 18 |

La transferencia bajó 67,1% en esta comparación. Las diferencias de LCP observadas
son de una muestra, no una promesa para usuarios reales. No hubo desborde horizontal.
INP no se midió: no se sustituye por cero ni se proclama aprobado.

## Otras mejoras comprobadas

- Tres suscriptores simultáneos de `/api/access/me` comparten una llamada; finalizada
  la respuesta, la siguiente llamada consulta de nuevo. Token distinto no comparte
  datos ni permite que una respuesta antigua sobreescriba el nuevo contexto.
- Búsqueda global: debounce 300 ms, cancelación de petición anterior, consulta en
  servidor, orden estable y páginas de 10 filas. Tamaño máximo API 50.
- Logos: prueba de 1200×400 a 512×171; normalización conserva transparencia/aspecto,
  elimina metadatos. Presupuesto común de una decodificación concurrente con 429.
- OCR: espera remota fuera de transacción, límites/timeout existentes, revalidación
  de documentos y consentimiento tras respuesta. No se cachea texto de identidad.
- Skeleton ARIA/OnPush reutilizable en dos listados, respetando reduced-motion.
- Assets con hash immutable; HTML revalidable; API privada no-store y sin gzip para
  evitar mezclar compresión de contenido sensible con secretos. Brotli/CDN no habilitados.

## Carga y recursos

`load-audit.mjs` solo admite el entorno localhost audit con datos ficticios, máximo
80 peticiones y 10 clientes. Mide lectura pública y expediente paginado, p50/p95/p99,
errores y throughput. La variante de 10 cuentas usa expedientes vacíos: no representa
OCR/emisión ni instituciones grandes. Resultado real de CI en TEST_RESULTS.

AWS se consultó en reposo: backend 367,1 MiB/768, PostgreSQL 44,43/384, IA 74,44/384,
frontend 3,242/128, MinIO 58,69/384, Mailpit 9,949/96 y túnel 15,23/128. Disco 8/38 GB.
Es una instantánea de la versión desplegada anterior, no una comparación de consumo
antes/después ni una medición bajo carga. No se aumentó ningún recurso del servidor.

## Reproducción

Desde la raíz, tras instalar dependencias y compilar:

```text
node scripts/measure-public-web.mjs --plain --output .local-backups/web-plain.json
node scripts/measure-public-web.mjs --output .local-backups/web-gzip.json
```

Usar `--chrome-channel chrome` si se utiliza Chrome instalado en vez de Chromium
Playwright. Para SQL, Maven `-Dtest=AccessQueryBudgetTests test`; exportar JSON con
`-Daudit.query-output=<ruta absoluta existente>`. Los comandos con `-D` deben ir
entre comillas en PowerShell cuando contengan puntos.

Para carga ejecutar el workflow Verify, que inicia Compose aislado, seed ficticio,
pruebas y carga, conserva informes y detiene servicios. No sustituir la URL por AWS.
Capacidad de 50–1000 usuarios, pruebas prolongadas/noisy-neighbor, EXPLAIN sobre
volumen representativo, INP y p75 real siguen pendientes.
