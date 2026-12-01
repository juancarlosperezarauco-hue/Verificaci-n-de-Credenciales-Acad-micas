# Verificación de Credenciales Académicas

Plataforma multitenant para que instituciones educativas creen, emitan, consulten y revoquen credenciales académicas verificables mediante código público y QR.

## Estado verificado y plan de continuación

Auditoría inicial del 13 de noviembre de 2026: se reprodujeron las 35 pruebas de
referencia y se comprobó V1–V13. La continuación entrega revisión previa de
organizaciones, recuperación/confirmación de correo y cierre de sesiones estudiantiles.
La continuación del 22/11 valida **298 pruebas** y Flyway **V1–V23**.
La continuación de prioridades, arranque y pruebas actuales está documentada en
[PRIORITY_READINESS.md](docs/PRIORITY_READINESS.md).
Incluye sesiones por dispositivo, límites de intentos y MFA optativo para administradores.
La auditoría de acciones críticas y la cola cifrada de correos con reintentos están implementadas.
Incluye reemplazo seguro del autenticador, renovación de respaldos MFA, retención
de registros técnicos y soporte de rotación de claves con recifrado por lotes.
Los registros institucionales antiguos pueden completar su perfil sin recrear cuentas.
El estudiante puede enviar documentos privados a una institución vinculada y consultar
su revisión; IDENTITY_REVIEW permite revisar únicamente envíos autorizados del tenant.

- [Arquitectura, DER, 18 módulos y riesgos](docs/AUDIT_V3.md).
- [Matriz de las 40 tareas e historias iniciales](docs/PRODUCT_BACKLOG_V3.md).
- [Primer sprint y criterios de aceptación](docs/SPRINT_01_V3.md).
- [Resultados y comandos de validación](docs/VALIDATION_V3.md).
- [Entrega prioritaria actual, ejecución y límites](docs/PRIORITY_01_DELIVERY.md).
- [MFA, sesiones y límites de acceso](docs/SECURITY_02_DELIVERY.md).
- [Auditoría y correo durable: alcance, pruebas y límites](docs/AUDIT_MAIL_DELIVERY.md).
- [Seguridad y perfil institucional histórico](docs/SECURITY_POLISH_DELIVERY.md).
- [Procedimiento de rotación de claves](docs/KEY_ROTATION_RUNBOOK.md).
- [Revisión documental: alcance, pruebas y QA visual pendiente](docs/IDENTITY_REVIEW_DELIVERY.md).
- [Menú lateral izquierdo y navegación por permisos](handoffs/codex-navigation.md).
- [Ciclo académico 1–9: funciones, prueba manual y límites](docs/ACADEMIC_CYCLE_DELIVERY.md).
- [Panel claro y servicios de credenciales separados](docs/WORKSPACE_POLISH.md).

El ciclo incluye expedientes, solicitudes/requisitos, aprobación separada,
plantillas versionadas, QR embebido, firma CMS, comparación pública de PDF,
reemplazos, avatar, disputas y conservación de evidencia. Blockchain mantiene
el adaptador de desarrollo. El OCR privado está integrado y el APK Android debug
compila; pruebas en teléfono y servicios externos siguen pendientes.
La firma criptográfica implementada no acredita por sí sola confianza legal.

## Arranque local sin borrar datos

Desde PowerShell 7, en la raíz del proyecto y con su `.env` privado configurado:

    ./scripts/start-local.ps1 -StartDocker -Build

El comando inicia exclusivamente el proyecto `verificacion-credenciales`, espera
sus servicios y verifica HTTP. Conserva claves y volúmenes; no detiene otros
proyectos ni limpia Docker. En Windows puede iniciar Docker Desktop.

Si backend y frontend ya se compilaron localmente, `-Build -Prebuilt` construye
las imágenes de ejecución sin volver a compilar Java/Angular dentro de Docker.
Al repetir el comando sin `-Build` se reutilizan las imágenes existentes.

## Flujo funcional

1. Se registra una institución como universidad, colegio, instituto, academia, centro de formación u otro tipo. Su solicitud queda pendiente de revisión.
2. El administrador puede completar su perfil, logo y respaldo. El SUPER_ADMIN aprueba la organización antes de habilitar estudiantes, equipo y emisión; las observaciones se corrigen y reenvían desde el perfil.
3. El estudiante crea una cuenta personal global con correo y contraseña en `/student/register`, accede en `/student/login` y completa o edita su perfil dentro de Mi expediente mediante un asistente de tres pasos: nombre y fecha de nacimiento, CI, y país/departamento.
4. Después de completar el perfil, el estudiante comparte su código de búsqueda `EST-…`. La institución lo pega en Estudiantes → Buscar y registrar, consulta sus datos básicos y lo vincula a su padrón para emitirle documentos.
5. Selecciona uno o varios estudiantes, genera el PDF con logo y colores institucionales o adjunta un PDF propio.
6. Emite la credencial y comparte su código o QR de verificación.

## Organización modular

- `auth` y `tenant`: registro, autenticación y aislamiento de instituciones.
- `identity`: cuenta e identidad global del estudiante, independientes de las instituciones.
- `consent`: autorización por institución, códigos de un solo uso, vencimiento y registro de acceso.
- `student`: consulta de estudiantes que han autorizado a la institución; entidades anteriores conservadas para compatibilidad histórica.
- `credential`: creación, emisión, revocación y verificación de documentos vinculados a estudiantes.
- `academic`: programas por periodo y expedientes institucionales.
- `workflow`: solicitudes, requisitos, revisión y aprobación por personas distintas.
- `template` y `signing`: versiones de documentos y firma criptográfica institucional.
- `identityreview`: revisión institucional, disputas y ciclo de vida de evidencia privada.
- `storage`: almacenamiento de archivos mediante MinIO/S3.
- `audit`: eventos transaccionales de acciones críticas y consulta por ámbito.
- `mail`: cola cifrada persistente, reclamaciones con lease y reintentos SMTP.
- `blockchain`: puerto de anclaje desacoplado de la emisión.
- Frontend por funcionalidades: `register`, `login`, `students`, `credentials`, `dashboard` y `verify`.

Las cuentas de estudiantes son globales. Las credenciales y autorizaciones mantienen su institución propietaria.
Cada estudiante tiene un código de búsqueda aleatorio reutilizable, distinto de su identificador interno.
Compartirlo permite a una institución autenticada registrarlo; no revela su correo ni historial académico.
El código permanece estable hasta que el estudiante lo cambie. Al cambiarlo se invalidan búsquedas futuras con el código anterior,
pero se conservan los vínculos y documentos existentes. Solo el estudiante puede ver o cambiar su propio código.
El registro repetido en la misma institución es idempotente. Una autorización retirada no se reactiva con el mismo código.
Cada nueva vinculación registra institución, usuario institucional y fecha en el historial de autorizaciones.
También se mantiene la alternativa de generar códigos temporales destinados a una institución específica.
El endpoint de canje solo entrega identificador interno, nombre, fecha de nacimiento, país, departamento, tipo y número de documento.
Los códigos temporales usan UUID aleatorio (122 bits de aleatoriedad), se guardan como SHA-256, caducan en 15 minutos y se consumen con bloqueo transaccional. El código EST reutilizable se conserva en la cuenta del estudiante y no tiene ese vencimiento.
El vínculo usado permanece activo hasta que el estudiante retire esa autorización; la expiración limita el canje inicial.
Retirarla bloquea nuevas consultas y emisiones, pero no borra las credenciales emitidas ni información previamente consultada.
El historial personal muestra documentos emitidos y revocados de todas las instituciones, excluyendo borradores.
Las tablas anteriores se conservan en V3; no se fusionan personas por nombre ni se asignan documentos históricos a cuentas sin comprobación.
La unicidad se aplica a país + tipo + número de documento normalizados y al correo. La identidad es declarada por el usuario:
la comprobación documental, recuperación de cuenta y resolución de identidades duplicadas con diferentes documentos requieren un flujo posterior.

## Primera entrega funcional

- Registro de una organización con su administrador.
- Inicio de sesión con JWT: `SUPER_ADMIN` global, `TENANT_ADMIN` institucional,
  trabajadores `CUSTOM` con roles/permisos por tenant y estudiantes globales independientes.
  Los roles históricos `ADMIN`, `ISSUER` y `AUDITOR` conservan compatibilidad.
- Separación de usuarios y credenciales por organización.
- Creación de credenciales en borrador.
- Perfil institucional con logo, tres colores, estilo moderno/clásico/minimalista y datos del firmante.
- Centro de Gestión Académica con avisos, fechas importantes, recursos y accesos rápidos administrables por institución.
- Documento de respaldo institucional en MinIO con huella SHA-256.
- Emisión por lotes para hasta 100 estudiantes y generación automática de certificados PDF con OpenPDF.
- Carga del documento PDF en MinIO y cálculo de su hash SHA-256.
- Emisión y anclaje mediante un puerto blockchain; la implementación actual es un adaptador de desarrollo reemplazable.
- Generación de QR, consulta pública y revocación con motivo.
- Panel web responsive, API documentada con OpenAPI y migraciones Flyway.
- Microservicio FastAPI preparado para funciones con Google Gemini.

## Tecnologías incluidas

- Angular 20, TypeScript 5.8, Tailwind CSS 4 y RxJS.
- Java 21, Spring Boot 3.5, Spring Security, JPA/Hibernate y JWT.
- PostgreSQL 16 y Flyway.
- MinIO para documentos, Mailpit para correo local y FastAPI para IA.
- Docker Compose para el entorno de desarrollo completo.

> El Compose fija una compilación comunitaria de MinIO basada en la última versión corregida de Community Edition, ya que el proyecto oficial dejó de distribuir imágenes precompiladas.

## Ejecución con Docker

1. Copia `.env.example` como `.env` y cambia los secretos.
   JWT_SECRET, MFA_ENCRYPTION_KEY y MAIL_ENCRYPTION_KEY son obligatorios e independientes.
   Las dos últimas deben contener exactamente 32 bytes en base64 y conservarse
   para restaurar MFA y los correos pendientes.
   No se aceptan las claves JWT públicas de ejemplo. Para generar las tres claves
   en una instalación nueva sin imprimirlas, desde PowerShell 7 en la raíz:

```powershell
$localJwt = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
$localMfa = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$localMail = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$envFile = Join-Path (Get-Location) '.env'
$envLines = (Get-Content -LiteralPath $envFile) -replace '^JWT_SECRET=.*$', ('JWT_SECRET=' + $localJwt)
$envLines = $envLines -replace '^MFA_ENCRYPTION_KEY=.*$', ('MFA_ENCRYPTION_KEY=' + $localMfa)
$envLines = $envLines -replace '^MAIL_ENCRYPTION_KEY=.*$', ('MAIL_ENCRYPTION_KEY=' + $localMail)
[System.IO.File]::WriteAllLines($envFile, $envLines, [System.Text.UTF8Encoding]::new($false))
```

En una instalación existente, conserva las claves configuradas: no ejecutes el
generador para reemplazarlas. La actualización desde versiones anteriores a V15
requiere iniciar sesión una vez, porque esos JWT no tienen sesión persistida.
V17 conserva los JWT y datos cifrados anteriores mediante la clave `legacy`;
para una rotación planificada, sigue el procedimiento enlazado arriba.

2. Inicia Docker Desktop.
3. Ejecuta:

```powershell
docker compose up --build
```

Servicios disponibles:

- Aplicación: http://localhost:4200
- API y Swagger: http://localhost:8080/swagger-ui.html
- Consola MinIO: http://localhost:9001
- Mailpit: http://localhost:8025
- Servicio IA: http://localhost:8000/docs

### Despliegue con compilación local

Para reutilizar Java y Node instalados y construir imágenes pequeñas:

```powershell
cd backend
.\mvnw.cmd verify
cd ../frontend
npm ci
npm run build
cd ..
docker compose -f docker-compose.yml -f compose.prebuilt.yml up --build -d
```

Los puertos alternativos de este equipo están en el archivo local `.env` (excluido de Git).
En este equipo: web 4300, API 18080 (8080 ocupado por otro proyecto), MinIO 9100/9101 y Mailpit 1125/8125.
Las copias de seguridad locales se excluyen de Git en `.local-backups/`.

## Crear la primera organización

Con los contenedores iniciados, ejecuta en PowerShell:

```powershell
$body = @{
  organizationName = "Universidad Demo"
  organizationSlug = "universidad-demo"
  institutionType = "UNIVERSIDAD"
  email = "admin@universidad.edu"
  password = "Cambiar123!"
} | ConvertTo-Json

Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/auth/register" `
  -ContentType "application/json" `
  -Body $body
```

Después ingresa con esos datos y completa el perfil institucional. El registro
legacy también queda pendiente: no habilita emisión hasta la revisión del SUPER_ADMIN.

## Seguridad de la cuenta estudiantil

El estudiante accede a `/student/security` desde su expediente. Puede confirmar
su correo, cambiar contraseña/correo y desactivar su cuenta sin borrar credenciales.
Recuperación pública en `/student/recover`. Los enlaces se entregan en Mailpit
durante desarrollo, no a correos externos. Los límites de intentos están activos;
MFA es optativo para cuentas administrativas y todavía no se ofrece a estudiantes.

## Seguridad administrativa

En Seguridad de la cuenta se pueden consultar/cerrar sesiones, configurar MFA,
cambiar autenticador o renovar los códigos de respaldo. Estas dos últimas acciones
requieren contraseña y segundo factor vigente; la nueva semilla solo sustituye a
la anterior después de confirmar. Los respaldos se muestran una vez.

SUPER_ADMIN dispone de `/superadmin/security` para consultar política de retención,
identificadores públicos de claves y pendientes; puede ejecutar limpieza o recifrado
con confirmación. La UI no recibe ni muestra claves privadas. La retención predeterminada
es de 30 días para registros técnicos terminales; no borra cuentas, documentos ni auditoría.

## Ejecución sin contenedores de aplicación

Se requiere PostgreSQL y MinIO activos. Luego:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

En otra terminal:

```powershell
cd frontend
npm install
npm start
```

## Estructura

```text
backend/       API REST y reglas de negocio
frontend/      Aplicación web Angular
ai-service/    Microservicio FastAPI/Gemini
docker-compose.yml
```

## Estado y auditoría

El [informe integral](docs/audit/MASTER_AUDIT_REPORT.md) contiene el inventario
actual, hallazgos, métricas reproducibles, resultados de pruebas, riesgos pendientes
y procedimiento de reversión. Incluye enlaces a seguridad, base de datos,
rendimiento, operación y observabilidad.

Están implementados identidad estudiantil global, organizaciones y RBAC, revisión
documental/disputas, expedientes, solicitudes/aprobaciones, plantillas, firma de
prueba y verificación, reportes/notificaciones, OCR y cliente Android. Blockchain
es un puerto de demostración; pagos/Stripe no forman parte del alcance actual.
La transición a operación comercial, servicios externos y capacidad sostenida
requiere las verificaciones pendientes del informe. La auditoría de código no se
despliega automáticamente en la demo AWS.
