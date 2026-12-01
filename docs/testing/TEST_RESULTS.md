# Plan y resultados de pruebas

Base inicial b37f386; datos ficticios; sin carga contra AWS. Docker Desktop estaba
apagado y el equipo tenía poca memoria disponible: no se arrancaron otros proyectos
ni se detuvieron servicios ajenos. PostgreSQL/contenedores se validan en GitHub CI.

## Local, 01/12/2026

| Comprobación | Resultado | Evidencia local excluida de Git |
|---|---|---|
| Maven verify completo, Java 21 | 184 ejecutadas, 0 fallos, 0 errores, 1 omitida | backend-full.log |
| Angular ChromeHeadless | 127 aprobadas | frontend-pagination.log |
| Angular production build + gzip | Aprobado, 64 JS/CSS comprimidos | frontend-build.log |
| Python unittest en venv final | 12 ejecutadas, 0 fallos, 2 omitidas: OCR y evidencia de imagen | ai-tests-final.log |
| Gates de auditoría | 7 aprobadas: críticos, datos incompletos, extensiones SARIF y excepciones | scripts/tests/test_audit_gates.py |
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

Código validado: `53c275e06d6f2ac95d7d70fe9c5da4876d910245`. Los cambios posteriores
de cierre son documentación y evidencias, sin modificar el código ejecutado.

- [Verify aprobado](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/actions/runs/46674613659):
  backend/PostgreSQL **184**, Angular **127**, Flutter **30**, Python/OCR nativo
  **12**, gates de auditoría **7** y navegador **16** aprobadas. Estas suites suman
  **376** pruebas; backend sin omisiones. Builds web, backend y APK debug correctos;
  la validación de firma rechaza un release sin clave privada.
- [CodeQL aprobado](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/actions/runs/46674613773):
  TypeScript/JavaScript y Python sin hallazgos. Java: CSRF desactivado, puntuación
  de regla 8.8, revisado por el modelo Bearer/stateless. No se borra ni rebaja el
  hallazgo. No hay resultados críticos de SAST en este alcance.
- [Límites de despliegue aprobados](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/actions/runs/46674613572):
  scripts/configuraciones de la demo comprobados; no ejecuta despliegue AWS.
- OSV: 164 componentes, 0 avisos sin clasificar, 2 excepciones condicionadas Spring
  con vencimiento 15/01/2027. Historial Git: 1323 blobs, 4 patrones, 0 coincidencias
  y 0 blobs omitidos. No equivale a detectar toda contraseña genérica.
- Nginx: arranque y gzip/caché/cabeceras correctos. El probe verifica que un canary
  de query, Cookie y Authorization no aparece en logs y sí existe respuesta JSON segura.

Trivy conserva **dos entradas críticas de Spring** no aplicables a las funciones
actuales y cubiertas por la política exacta/expirable. Frontend: 0 críticos/altos.
IA: 0 críticos y **una entrada alta** del SBOM pip/setuptools sin el módulo vulnerable.
El test `PIP_VENDOR_REVIEW` confirma esa ausencia y ninguna instalación independiente
vulnerable; ver VENDORED_PACKAGE_REVIEW. No se presenta el reporte bruto como «cero
avisos». Se escanearon tres imágenes de aplicación; host y servicios de infraestructura
no quedan certificados por ello.

Los fallos iniciales de CI se corrigieron: dependencias dev críticas/altas, pools
de contextos agotando PostgreSQL (máximo 3/idle 0 en CI), regex Nginx sin comillas,
instalador antiguo e imágenes con bibliotecas vulnerables. Las pruebas de gates
comprueban que los fallos de análisis no se conviertan en falsos aprobados.
Resultados agregados: [CI_EVIDENCE](../audit/CI_EVIDENCE.json).

## Carga y límites

Dos cargas controladas: 40 peticiones/4 clientes y 60/10 clientes con 10 cuentas
ficticias distintas. p95 máximo configurado 3000 ms; métricas por verificación y
expediente personal. La segunda variante consulta expedientes nuevos vacíos. Solo
localhost fijo y variable E2E_ALLOW_FIXTURES=isolated-audit; límites duros del script.
Se cierran las sesiones sintéticas también ante fallos parciales de preparación.

| Carga final | Casos | Fallos | p50/p95/p99 público (ms) | p50/p95/p99 expediente (ms) |
|---|---|---|---|---|
| 40 peticiones, 4 clientes, 1 cuenta fixture | 20 + 20 | 0 | 10 / 16 / 19 | 14 / 28 / 30 |
| 60 peticiones, 10 clientes y cuentas distintas | 30 + 30 | 0 | 18 / 36 / 38 | 19 / 41 / 51 |

Son ráfagas de menos de un segundo sobre un runner preparado y datos mínimos;
no equivalen a usuarios activos sostenidos ni a capacidad comercial garantizada.

No se ejecutó ensayo de 50/100/500/1000 usuarios, saturación prolongada, noisy
neighbor entre tenants grandes, restauración de la auditoría en AWS ni pentest
independiente. Pixel emulado no equivale a teléfono físico; Android CI compila y
prueba componentes, no certifica todos los fabricantes. Lighthouse/INP real y RUM
p75 siguen sin medir. No se sustituyen estos pendientes por cifras estimadas.

## Reproducción

Backend: `backend/mvnw verify` (o `mvnw.cmd` en Windows). Frontend: `npm ci`,
`npm test -- --watch=false --browsers=ChromeHeadless`, `npm run build`. IA: desde
`ai-service`, instalar requirements y `python -m unittest discover -s tests -v`;
OCR_NATIVE_TEST=true se usa en la imagen runtime construida con Tesseract y las
dependencias verificadas. Android: workflow y scripts/setup-mobile.ps1.

Para el conjunto PostgreSQL/Compose/carga usar `.github/workflows/verify.yml`:
crea claves desechables, levanta `credentials-v3-audit`, ejecuta fixtures y tests,
sube artefactos y hace down sin tocar volúmenes del proyecto principal. No publicar
fixture.json, ci.env, contraseñas ni tokens como evidencia.
