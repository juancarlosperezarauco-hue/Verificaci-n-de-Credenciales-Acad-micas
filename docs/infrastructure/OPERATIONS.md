# Operación, despliegue y capacidad

La auditoría no cambió AWS ni creó recursos de pago. La demo EC2/Compose conserva
su versión anterior y túnel HTTPS temporal. Ninguna prueba de carga apunta a ella.
No se comparte una URL de localhost como si fuera un despliegue público.

## Preparación comercial

Conservar servicios privados PostgreSQL/MinIO/SMTP. El frontend es la entrada;
backend/IA no requieren puertos públicos. Mantener SSM y grupos de seguridad
restrictivos, IMDSv2 y secretos en archivos protegidos/gestor autorizado. No abrir
5432, 9000, Mailpit ni Actuator para resolver problemas de conectividad.

Antes de desplegar esta rama:

1. Revisar los resultados CI y la matriz de pendientes. Respaldar base y objetos,
   registrar checksums y probar restauración en entorno separado.
2. Preparar roles de base separados según DATABASE_REVIEW. El perfil production
   requiere nuevas variables Flyway; no iniciar sin ellas ni reutilizar superusuario.
3. Mantener claves independientes, SMTP real autenticado con STARTTLS, URLs HTTPS
   y JDBC verify-full; firma de demostración desactivada en perfil comercial.
4. Construir artefactos del SHA aprobado, escanear imágenes y verificar readiness.
   Mantener versión previa disponible para reversión. No borrar volúmenes.
5. Validar superadmin, organización y estudiante; permisos negativos; archivo,
   emisión/QR/revocación; outbox y APK. Los tokens antiguos sin aud requieren relogin.
6. Observar errores, pool, 429, memoria y latencia. Revertir según ROLLBACK_GUIDE
   si se incumplen los umbrales o aparecen regresiones.

La autorización de despliegue de versiones anteriores no se interpreta como
autorización para aplicar esta auditoría operativa al servidor automáticamente.

## Escalabilidad sin suposiciones

Se mantienen paginación, pools acotados, caché de assets y cuotas por tenant. Los
contadores de rate limit y sesiones persisten en PostgreSQL y pueden compartirse
entre réplicas. La outbox existente usa leases. Claves y almacenamiento deben ser
compatibles entre réplicas; no guardar evidencia académica en disco efímero local.

No se ha montado ni probado un balanceador ni varias réplicas. El presupuesto de
decodificación de imágenes y OCR es por proceso: al aumentar réplicas cambia la
concurrencia total, que deberá contrastarse con memoria, DB e IA. No equivale a
aislamiento de recursos garantizado por organización.

Siguiente prueba: restauración ficticia con volumen representativo, 10 → 50 clientes,
mezcla de lecturas/escrituras/archivos y tenants, ramp-up gradual, p50/p95/p99,
errores, CPU/RSS/GC/pool, duración sostenida, parada por saturación. No ejecutar
50–1000 clientes en una EC2 universitaria sin presupuesto y autorización.

SSR/SSG podría beneficiar la landing pública, pero no se reconstruye Angular sin
medir SEO/TTFB. Dashboards mantienen CSR/lazy routes. Tablas intervenidas usan
páginas pequeñas; virtualización no está justificada con 10 filas. CDN/Brotli
requieren una terminación compatible y pruebas de contenido/cabeceras; gzip sí
está preparado y comprobado por build y test de Nginx.

## Coste

Coste adicional de infraestructura aprovisionada durante esta auditoría: ninguno,
porque no se creó recurso alguno. Las ejecuciones CI consumen la cuota/facturación
existente de GitHub según la cuenta; no se calculó un importe. AWS ya desplegado
sigue teniendo su consumo habitual, que aquí no se estima ni se promete gratuito.
CDN, balanceo, recolector, RUM, alertas y copias externas requieren elección y
presupuesto; no se contrataron. No se aumentó memoria/tamaño de EC2.
