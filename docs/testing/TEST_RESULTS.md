# Plan y resultados de pruebas

Base inicial b37f386; datos ficticios; sin carga contra AWS. Docker Desktop estaba
apagado y el equipo tenía poca memoria disponible: no se arrancaron otros proyectos
ni se detuvieron servicios ajenos. PostgreSQL/contendores se validan en GitHub CI.

## Local, 01/12/2026

| Comprobación | Resultado | Evidencia local excluida de Git |
|---|---|---|
| Maven verify completo, Java 21 | 184 ejecutadas, 0 fallos, 0 errores, 1 omitida | backend-full.log |
| Angular ChromeHeadless | 127 aprobadas | frontend-pagination.log |
| Angular production build + gzip | Aprobado, 64 JS/CSS comprimidos | frontend-build.log |
| Python unittest en venv | 11 ejecutadas, 0 fallos, 1 omitida por OCR nativo | ai-tests.log |
| OSV runtime Maven/Python resueltos | 164 componentes, 0 avisos sin clasificar; 2 excepciones condicionales Spring | final-runtime/osv-runtime.json y SBOM |
| npm audit producción | 0 avisos | npm-production.json |
| npm audit completo / e2e | 10 moderados dev / 0 avisos | npm-frontend.json / npm-e2e.json |
| Escaneo histórico inicial de secretos | 1203 blobs, 0 coincidencias de cuatro patrones | secret-history.json |
| SQL comparable antes/después | Presupuestos 2/2/2/3 cumplidos | queries-before/after/final.json |
| Laboratorio público lento | 2 variantes × 2 viewports, sin desborde; cifras en PERFORMANCE_BENCHMARKS | web-plain.json, web-gzip.json |
| Sintaxis scripts / git diff --check | Aprobado | Consola local |

La omisión backend corresponde al test reservado para PostgreSQL real; no se
considera aprobada por H2. El OCR nativo requiere Tesseract, presente en la imagen
de CI. Un test unitario mock de privilegios no ensaya toda una transición de roles.

## Cobertura de regresión y seguridad

Suite Java existente más pruebas nuevas de JWT/audiencia/issuer/expiración,
sesión idle/MFA/revocación, cuerpo JSON fragmentado, presupuesto por usuario/tenant,
roles runtime, MIME/PDF/WebP, consultas constantes, Actuator denegado y paginación
global. Se conserva la prueba de emisión y archivos con un PDF real válido en vez
de bytes que solo aparentaban su cabecera.

OCR: un servidor HTTP controlado retira consentimiento durante la llamada; la
respuesta se rechaza sin registrar análisis; una llamada posterior válida confirma
liberación del permiso de concurrencia. Angular: token no enviado fuera del origen,
deduplicación por sesión/cancelación/error, búsquedas temporizadas, filtros y API.

CI Verify mantiene pruebas Android, PostgreSQL 16/Flyway validate, frontend, OCR
nativo, seed académico, navegadores desktop/Pixel 7, emisión/QR/revocación y prueba
real de Nginx gzip/caché/cabeceras. Añade historial Git/OSV/SBOM y Trivy de tres
imágenes. Los errores de escaneo no se interpretan como resultado limpio.

El workflow independiente `static-analysis.yml` ejecuta CodeQL security-extended
para Java, JavaScript/TypeScript y Python, guarda SARIF y bloquea resultados de
severidad de seguridad >=9 o análisis incompletos. El modo Java sin build no cubre
código generado; Flutter se comprueba con `flutter analyze`, no con CodeQL. Su
resultado se registra junto con las demás comprobaciones; configurar no equivale
a haber aprobado el análisis.

## Registro CI

Primera ejecución: los tests Angular aprobaron, pero el gate detectó dos nuevos
avisos dev (crítico/alto) y bloqueó. Se actualizó el lock compatible y se repite.
PostgreSQL alcanzó su límite por pools de contextos Spring retenidos en la suite;
se acota cada pool CI a 3 conexiones, mínimo idle 0, sin cambiar recursos productivos.

Pendiente de ejecución al crear esta revisión. Se actualizará este apartado con
URL/SHA, resultados reales, contenedores y carga antes de cerrar la entrega.
No se declara aprobación de pruebas que todavía no han corrido.

## Carga y límites

Dos cargas controladas: 40 peticiones/4 clientes y 60/10 clientes con 10 cuentas
ficticias distintas. p95 máximo configurado 3000 ms; métricas por verificación y
expediente personal. La segunda variante consulta expedientes nuevos vacíos. Solo
localhost fijo y variable E2E_ALLOW_FIXTURES=isolated-audit; límites duros del script.
Se cierran las sesiones sintéticas también ante fallos parciales de preparación.

No se ejecutó ensayo de 50/100/500/1000 usuarios, saturación prolongada, noisy
neighbor entre tenants grandes, restauración de la auditoría en AWS ni pentest
independiente. Pixel emulado no equivale a teléfono físico; Android CI compila y
prueba componentes, no certifica todos los fabricantes. Lighthouse/INP real y RUM
p75 siguen sin medir. No se sustituyen estos pendientes por cifras estimadas.

## Reproducción

Backend: `backend/mvnw verify` (o `mvnw.cmd` en Windows). Frontend: `npm ci`,
`npm test -- --watch=false --browsers=ChromeHeadless`, `npm run build`. IA: instalar
requirements y `python -m unittest discover -s tests -v`; OCR_NATIVE_TEST=true
solo con Tesseract. Android: workflow y scripts/setup-mobile.ps1.

Para el conjunto PostgreSQL/Compose/carga usar `.github/workflows/verify.yml`:
crea claves desechables, levanta `credentials-v3-audit`, ejecuta fixtures y tests,
sube artefactos y hace down sin tocar volúmenes del proyecto principal. No publicar
fixture.json, ci.env, contraseñas ni tokens como evidencia.
