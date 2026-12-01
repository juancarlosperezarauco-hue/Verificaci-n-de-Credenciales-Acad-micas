# Observabilidad y alertas: estado real

La aplicación ya tiene health/readiness/liveness, Actuator/Micrometer, registros de
auditoría persistentes con actor/tenant/recurso y correlación X-Request-ID generada
por el servidor. Outbox y mantenimiento cuentan con consulta administrativa.
El perfil production expone solo health/info sin detalles; otros Actuator requieren
SUPER_ADMIN por defensa adicional. No se abrieron endpoints de métricas al público.

La auditoría configura histograma `http.server.requests` limitado a 5 ms–10 s y
SLOs de 100/300/500 ms, 1/3 s. Se conservan etiquetas de ruta templada/resultado;
no se añade email, CI, token, UUID de usuario ni tenant a series métricas. Evitar
cardinalidad ilimitada y filtración de identificadores en logs/trace.

## Comprobación y operación

Nginx utiliza acceso JSON sin IP, URL/query, cookies ni bearer; conserva método,
estado, bytes, duración y X-Request-ID de respuesta. El probe `audit-frontend-logs.py`
lo comprueba con un canary ficticio en Compose audit. Los registros externos de
proxy/edge deben revisarse por separado antes de habilitar recolección comercial.

- Correlacionar X-Request-ID de la respuesta con el evento de auditoría autorizado.
  No aceptar cabeceras arbitrarias como identidad ni registrar Authorization/cuerpos.
- Vigilar errores 5xx, latencia p95/p99 por ruta, Hikari activas/pendientes/timeout,
  CPU/RSS/GC y reinicios. Separar 429 previstos de fallos del servicio.
- Revisar intentos de login, MFA, recuperación, revocación, cambios de rol, estado
  institucional y acceso a documentos. La auditoría persistida no equivale a un
  detector automático de fraude ni a un SIEM.
- Vigilar outbox fallida/antigua y almacenamiento/respaldo. Una copia en el mismo
  host no sustituye una restauración externa probada.

Umbrales iniciales propuestos, **no alertas desplegadas**: error 5xx >1% por 5 min
con muestra suficiente; p95 lecturas >1 s durante 10 min; pool >80% sostenido o
timeouts >0; memoria >85% durante 10 min; disco >80%; backup sin éxito >24 h;
outbox pendiente >15 min. Ajustarlos a la línea base real y al calendario de uso.

## Integraciones pendientes

No hay collector OpenTelemetry, exportador OTLP, panel/alertmanager ni RUM nuevos
desplegados. Se mantiene correlación propia, no se afirma tener trazas distribuidas
completas. Si se autoriza: collector privado, endpoint TLS autenticado, muestreo
limitado y redactado; trazas por frontend/backend/IA y propagación validada; probar
coste y cardinalidad antes de ampliarlo. No exportar payload académico ni OCR.

Para RUM: consentimiento y política de retención, reportar únicamente LCP/CLS/INP,
viewport/ruta templada y versión; excluir rutas de tokens y cualquier campo de
formulario. No capturar sesiones/replay por defecto. Calcular p75 sobre muestras
reales suficientes. El laboratorio incluido no reemplaza esa medición.

El recolector, proveedor y destinatarios de alertas requieren definición operativa;
no se enviaron mensajes a terceros ni se activó un servicio facturable.
