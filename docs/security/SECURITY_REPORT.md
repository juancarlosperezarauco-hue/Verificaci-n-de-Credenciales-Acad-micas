# Seguridad: controles, pruebas y riesgo residual

Consultar la [matriz](../audit/FINDINGS_MATRIX.md) para gravedad, impacto, estado y
archivos. No se realizó intrusión sobre la demo ni un pentest externo exhaustivo.

## Controles revisados y conservados

- Contraseñas con BCrypt; validación del servidor; JWT firmado con algoritmo
  restringido, issuer, vencimiento, sesiones revocables y versión de seguridad.
  Se añadieron audiencia e inactividad. MFA y recuperación cifrada existentes se
  prueban; su configuración efectiva por cada administrador es una tarea operativa.
- SUPER_ADMIN global sin tenant; TENANT_ADMIN limitado a su organización;
  roles personalizados con permisos por organización; STUDENT global independiente.
  El servidor carga permisos actuales y comprueba estado del tenant en cada petición.
- Consultas JPA/SQL parametrizadas, validación de identificadores, pertenencia
  institucional y claves compuestas. Pruebas negativas impiden modificar roles,
  alumnos, documentos y recursos ajenos. UUID no reemplaza autorización.
- Bearer en cabecera; la autenticación actual no usa cookies automáticas. CSRF
  desactivado es coherente con ese modelo. Si se migra a cookies, será obligatorio
  diseñar protección CSRF, SameSite/Secure/HttpOnly y adaptar web/APK conjuntamente.
- Angular conserva escape/interpolación. La inspección no encontró bypasses de
  sanitización ni evaluación dinámica en el código de aplicación revisado. Esto
  no certifica todas las rutas frente a XSS. CSP mantiene scripts propios y estilos
  inline compatibles con Angular/CDK; no se agregó `unsafe-eval`.
- CORS con origen configurado; perfil production requiere HTTPS externo y
  PostgreSQL `sslmode=verify-full`. Swagger desactivado en producción. API y archivos
  privados con `no-store`; HTML de recuperación sin registro de tokens en Nginx.
- Evidencia personal cifrada y descarga autorizada; CI con imágenes normalizadas,
  metadatos eliminados y límites existentes. Evidencia institucional ahora se
  valida por contenido. PDF con acciones activas se rechaza. No se añadió antivirus:
  la validación estática no garantiza detectar todo contenido malicioso.
- Contenedores backend/IA ya usan usuario sin privilegios. Compose mantiene
  filesystem de solo lectura, límites de memoria/PID, capabilities eliminadas y
  no-new-privileges donde ya correspondía. El master de Nginx conserva su modelo
  habitual; migrar sus puertos requiere comprobar Compose/proxy antes de cambiarlo.
- Operaciones académicas mantienen separación de solicitante/revisor, bloqueos,
  idempotencia de emisión y auditoría. Correo permanece en outbox con reintentos
  y leases. No se retiró ningún control para reducir consultas.

## Dependencias

Se conserva Java 21/Spring Boot 3.5.16. Cambios: Tomcat 10.1.59, Jackson BOM 2.21.7,
PostgreSQL JDBC 42.7.12, commons-lang3 3.18.0, Log4j 2.25.5, Guava 33.7.2-jre,
snappy-java 1.1.10.9, MinIO 8.6.0, OkHttp JVM 5.1.0; FastAPI 0.165.0 y Starlette
1.10.0; Nginx 1.30.8-alpine. OkHttp JVM es explícito por el cambio de metadata
transitiva de MinIO. ImageIO WebP 3.15.3 se incorpora porque WebP ya era un formato
aceptado y Java no lo decodifica de fábrica. No hay paquetes nuevos solo decorativos.

Inventario final local: 164 coordenadas Maven/Python resueltas; OSV no devuelve
avisos sin clasificar. **Sí permanecen dos avisos en spring-webmvc 6.2.19**:
GHSA-j9f9-w8pj-32f8 y GHSA-pc63-qcmh-9cmg. Son escenarios SSE de fragmentos y
XsltView, ausentes de la aplicación. La prueba arquitectónica obliga a revisarlos
si aparecen esas funciones. Excepciones vencen el 15/01/2027; el gate falla al
caducar. No se declara que la biblioteca esté parcheada. La corrección 6.2 requiere
soporte del proveedor; no se compró licencia ni se saltó a Spring 7/Boot 4.

npm producción: 0 avisos en la consulta realizada. npm completo: 10 moderados
de herramientas de desarrollo. e2e: 0. La solución propuesta por npm implica una
versión mayor de CLI; se requiere actualización compatible con Angular 20 o un
plan explícito de migración. `npm audit --force` no se utilizó.

La primera comprobación CI encontró además GHSA-ghv9-86vm-4v8m (crítico,
cross-spawn 7.0.6) y GHSA-v775-f652-7rv6 (alto, engine.io 6.6.11), ausentes de la
respuesta local inicial. Se actualizaron dentro de los rangos compatibles a
cross-spawn 7.1.2 y engine.io 6.6.13 (ws transitivo 8.23.1). Son herramientas de
desarrollo/pruebas, no código entregado por Nginx. El nuevo audit vuelve a informar
solo diez moderados; CI permanece como verificación independiente.

El inventario dentro del contenedor detectó pip 25.0.1 heredado de la imagen base,
distinto de pip 26.2.1 del venv local. El Dockerfile fija actualización a pip 26.3
antes de instalar requirements. Se conserva ese hallazgo y se vuelve a analizar
la imagen real, sin excluir el instalador del inventario para ocultar avisos.

CI exporta dependencias reales de Maven y del contenedor Python, genera SBOM
CycloneDX, consulta OSV y conserva excepciones/resultado. Trivy analiza las imágenes
de backend, frontend e IA y bloquea críticos. Los resultados de contenedor y su
alcance exacto constan en TEST_RESULTS; los avisos altos también se conservan para
revisión, aunque el gate de contenedor se centra en críticos.

CodeQL security-extended analiza Java, TypeScript/JavaScript y Python en un
workflow separado, con acción fijada a un commit. SARIF y resumen sin fragmentos
se conservan como evidencia; el gate rechaza severidad de seguridad >=9 e informes
incompletos. El modo sin build Java no analiza código generado ni reemplaza pruebas
funcionales. Se requiere completar su ejecución antes de declarar el SAST verificado.

## Secretos y CI

El escaneo inicial de 1203 blobs Git no encontró coincidencias de cuatro patrones:
ID de acceso AWS, token GitHub, clave API Google y PEM privado completo. Es un
escáner acotado, no gitleaks ni un detector universal de contraseñas genéricas.
Nunca imprime coincidencias: solo ruta, patrón, línea y fingerprint. Blobs mayores
de 1 MiB se contabilizan como omitidos. Se vuelve a ejecutar en CI sobre el historial.
No se reescribió Git porque no se confirmó una credencial filtrada en ese alcance.

No se añadieron secretos al repositorio. Ejemplos de configuración tienen valores
vacíos; la configuración de producción falla si faltan claves o son reutilizadas.
No hay secretos de Gemini/almacenamiento/SMTP en el bundle del navegador.

## Comprobaciones y pendientes

Las pruebas incluyen manipulación de audiencia/issuer/tiempo, permisos y tenant,
MFA/rotación/revocación, tamaño fragmentado, MIME falsificado, PDF inválido,
WebP real, reducción de imagen, concurrencia acotada y consentimiento retirado
durante OCR. Consultar [resultados](../testing/TEST_RESULTS.md).

La demo AWS aún usa rol administrativo PostgreSQL, correo de prueba, firma de
demostración y túnel temporal. El guard comercial y credenciales Flyway separadas
son preparación de código, no cambios operativos aplicados. Faltan verificación
independiente de restauración fuera del host, revisión humana de permisos/MFA,
escaneo dinámico profundo y pruebas en dispositivos Android reales. Se conserva
sessionStorage para compatibilidad: XSS con ejecución en el mismo origen sigue
siendo un riesgo; reducir el envío del token no lo elimina.

## Fuentes primarias

- [OWASP REST Security](https://cheatsheetseries.owasp.org/cheatsheets/REST_Security_Cheat_Sheet.html).
- [MinIO GHSA-h7rh-xfpj-hpcm](https://github.com/minio/minio-java/security/advisories/GHSA-h7rh-xfpj-hpcm).
- [Jackson GHSA-7hhh-6rmp-j9qf](https://github.com/FasterXML/jackson-core/security/advisories/GHSA-7hhh-6rmp-j9qf).
- [Guava GHSA-xxph-c9ww-hj94](https://github.com/google/guava/security/advisories/GHSA-xxph-c9ww-hj94).
- [Spring CVE-2026-47884](https://spring.io/security/cve-2026-47884/),
  [CVE-2026-47890](https://spring.io/security/cve-2026-47890/).
- [Nginx security advisories](https://nginx.org/en/security_advisories.html).
- [Cross-spawn](https://github.com/advisories/GHSA-ghv9-86vm-4v8m),
  [Engine.IO](https://github.com/advisories/GHSA-v775-f652-7rv6).
