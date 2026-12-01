# Recuperación MFA y cierre del piloto — 01/12/2026

## Resumen

Se implementó la política elegida por el usuario: dos SUPER_ADMIN globales y
distintos revisan la recuperación; el titular debe confirmar contraseña y TOTP
nuevo. Las aprobaciones no crean una sesión ni desactivan el factor anterior.
Se mantiene SUPER_ADMIN/TENANT_ADMIN/roles personalizados y STUDENT global.
El incremento incluye interfaz web, Android, auditoría, retención y Flyway V24.

Los revisores necesitan MFA, una sesión verificada, su contraseña actual y una
comprobación de identidad independiente. Se reevalúa su vigencia al preparar y
al finalizar. No se puede autoaprobar, votar dos veces ni consumir dos veces el
caso. Se preservan preparaciones ordinarias ajenas al caso. Al confirmar se
invalidan las sesiones, desafíos y respaldos anteriores y se entregan diez nuevos.

El piloto multitenant quedó integrado en main mediante PR #15. PR #16 contiene
esta recuperación; no se publica código directamente en main.

## Archivos modificados

- Backend: `security/MfaAccountRecovery*.java` (entidades, repositorios, servicio,
  controlador y limpieza), `UserMfa`, `MfaService`, `SecurityMaintenance`,
  `AuthRateLimitFilter`, `AppUserRepository`, `AuditAction`, `AuditTrail` y pruebas
  `MfaAccountRecoveryIntegrationTests`. Las rutas parten de
  `backend/src/main/java/bo/edu/uagrm/credenciales/`.
- Base: `backend/src/main/resources/db/migration/V24__mfa_assisted_recovery.sql`.
- Web: `core/mfa-recovery.api.ts`, páginas/ pruebas `features/account-security/mfa-recovery*`,
  `features/organization/access-login.page.ts`, rutas, navegación y enlace Android.
  Las rutas parten de `frontend/src/app/`.
- Android: `mobile/lib/core/mfa_recovery.dart`, páginas de recuperación y revisión,
  acceso, rutas, navegación, menú, pruebas, README y versión `0.3.0+3`.
- Aceptación: `e2e/tests/mfa-recovery.spec.ts`; prueba real de solicitud, reanudación,
  cancelación, conservación del factor anterior y pantalla de revisión.
- Seguridad de herramientas: `frontend/scripts/audit-dependencies.mjs` y pruebas,
  comando npm, workflow Verify, gitignore y `docs/security/DEV_TAR_ADVISORY.md`.
- Documentación: contrato/operación MFA, estado de cierre y este handoff.

## Migración y endpoints

V24 añade `mfa_account_recovery_requests`, `mfa_account_recovery_reviews` y
`user_mfa.pending_recovery_id`. Contiene unicidad de caso activo y voto por revisor,
clave compuesta que vincula caso/titular y restricciones contra autoaprobación.
Se preservan V1–V23. El migrador separado crea las tablas y sus privilegios por
defecto permiten DML al runtime sin otorgarle DDL.

POST `/api/auth/mfa/account-recovery/{request,status,setup,confirm,cancel}`.
GET `/api/platform/security/mfa-account-recovery?page=0&size=10`.
POST `/api/platform/security/mfa-account-recovery/{id}/reviews`.

Los secretos se envían en cuerpos POST y responden con no-store. Los hashes están
vinculados al caso; contraseñas, códigos, QR y tickets no se registran en auditoría.
La revisión está restringida a SUPER_ADMIN global; tenant y estudiante reciben 403.

## Pruebas ejecutadas

Código funcional `191bc4ede0202e375e4febb4226f8089e3a973a8`: workflow completo
**46757960597**, sus seis jobs aprobados; CodeQL **46757960744**. Incluye:

- **203 Java con PostgreSQL 16/Flyway V24, cero omisiones**; 16 nuevos casos de
  recuperación, concurrencia y restricciones SQL. El ensayo de roles restauró
  una copia y confirmó DML futuro, DDL migrador, ocho denegaciones y dos logins.
- **145 Angular**, **35 Flutter**, **12 IA** y **20 Playwright** escritorio/móvil.
  Compilaciones web, backend y APK debug; análisis Flutter aprobado.
- Piloto: **360 solicitudes/60 segundos**, seis clientes, tres instituciones y
  nueve escenarios, sin fallos; p95 máximo por escenario **35 ms**. No acredita
  capacidad comercial ni emisión/OCR concurrentes ni un piloto institucional.
- Cuatro pruebas del control npm y cuatro de auxiliares de carga. npm general
  conserva diez moderadas y un alto de herramientas condicionado; producción cero.
- Regresión local de seguridad: **34 Java/PostgreSQL**; H2: **15 aprobadas y una
  omitida de restricciones Flyway**. Esa omisión solo afecta H2: PostgreSQL ejecuta
  el caso completo en CI y valida la migración real.

El cierre de compatibilidad H2 es
`8f40239765b6b8cb18ad97b55e89a89a9d6f7996`; agrega una comprobación del motor al
test SQL, sin cambiar el comportamiento en PostgreSQL.

Commit final de implementación:
**`01bfd57abf3602ed4b5805ed129cf8198c8a9390`**. Añade un presupuesto persistente
compartido para fallos de contraseña en preparación/cancelación y para la
confirmación, independientemente de IP o nuevo QR. Agrega el caso 17 de recuperación;
H2 confirma **16 aprobados y una omisión SQL exclusiva de PostgreSQL**. La CI del
cierre, con la suite completa más ese caso, se verifica en PR #16 antes de integrar.
Los commits posteriores de este handoff solo contienen documentación.

## APK publicada

Workflow de release **46757148302** aprobado: fuente
`90ecc02d7eb7213b6b0ba3a61349f74b921d4ff9`. El árbol móvil es idéntico al del cierre
funcional. Se firmó localmente; ninguna clave de publicación se subió a CI.

[Android 0.3.0](https://github.com/juancarlosperezarauco-hue/Verificaci-n-de-Credenciales-Acad-micas/releases/tag/android-v0.3.0),
versión de prueba universitaria, código 3, mínimo Android API 24. APK y checksum
responden HTTP 200. La landing apunta al archivo publicado.

SHA-256: `d51c0bc4efd7fbcaab50895c9e11968ab8445faebb1e188500ae233092623eb7`.
Certificado Android: `9748317db6fe6c8a1a16a5b2e84633f80faf04275fe14650aa400111f49d9149`.

## Riesgos y operación

- En AWS se constató un solo SUPER_ADMIN activo, sin MFA. Para operar la política
  hay que designar dos revisores reales, con cuentas individuales y MFA; si el
  titular es superadmin, otros dos. No se inventaron ni compartieron cuentas.
- La comprobación humana y la aceptación en un teléfono físico siguen pendientes.
  Se conserva el procedimiento separado para una contraseña también perdida.
- tar 7.5.22 sigue sin parche: el aviso es condicional solo para sus consumidores
  de desarrollo asíncronos comprobados por SHA-256, con vencimiento 15/12/2026.
  Nuevos avisos, producción, cambios de fuentes o vencimiento bloquean CI. Se
  descartó bajar a 7.5.21 al reproducir también allí el problema del stream.
- Se conservan las excepciones Spring y de la distribución de setuptools,
  informes crudos y sus comprobaciones. No se presenta la demo como producción.
- SMTP real, PKI institucional/custodia/TSA, blockchain, Gemini/Firebase/push,
  restauración en otro host, alertas/RUM y carga representativa siguen pendientes.
- El despliegue utiliza un respaldo cifrado consistente antes de V24 y conserva
  roles de base, volúmenes, datos y túnel. Una reversión de aplicación debe cancelar
  preparaciones de recuperación antes de iniciar código anterior que no distingue
  ese tipo de preparación; no se elimina la migración ni se desactiva el MFA actual.
- Evidencias operativas y verificaciones públicas quedan en `.local-backups/`,
  fuera de Git. No contiene secretos este handoff.
