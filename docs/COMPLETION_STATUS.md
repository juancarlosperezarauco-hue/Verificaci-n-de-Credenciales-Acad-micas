# Estado actual del software

Actualizado el 01/12/2026. Sustituye el estado del 22/11; los registros anteriores
conservan sus fechas en los informes históricos. El inventario de base y sus riesgos están en
[MASTER_AUDIT_REPORT](audit/MASTER_AUDIT_REPORT.md). El cierre posterior desplegado
se registra en [PRIORITIES_DELIVERY_2026_12_01](PRIORITIES_DELIVERY_2026_12_01.md).
La recuperación MFA posterior y su operación se describen en
[MFA_ACCOUNT_RECOVERY](MFA_ACCOUNT_RECOVERY.md) y en el
[handoff actualizado](../handoffs/codex-mfa-recovery-2026-12-01.md).

## Núcleo funcional desarrollado

| Módulo | Funciones implementadas | Comprobación |
|---|---|---|
| Plataforma y tenants | SUPER_ADMIN global, alta/revisión/aprobación/observación/suspensión/desactivación; búsqueda y paginación global | Pruebas PostgreSQL de ámbitos/estados/permisos y Angular |
| Organización | Identificación legal y representante, alta general educativa, corrección de datos, logo/colores y archivo institucional | Flujos de alta, aprobación y validación de contenido |
| Equipo y RBAC | TENANT_ADMIN, trabajadores internos, roles personalizados y permisos; activar/desactivar usuarios y revocar acceso | Casos negativos entre tenants, revocación inmediata y sesiones |
| Estudiante global | Registro email/contraseña, perfil aparte, documento/fecha/país/departamento y código de búsqueda | Alta/perfil/canje/consentimiento y separación de cuentas laborales |
| Seguridad de cuenta | Correo, recuperación/cambio de contraseña y correo, sesiones, MFA y respaldos, recuperación con dos superadmins, privacidad/desactivación | Java/PostgreSQL/Angular/Flutter y outbox; responsables de revisión y correo real pendientes |
| Identidad | Avatar, evidencia cifrada de CI, consentimiento, revisión humana, estados, disputas y retención | Pruebas de autorización, OCR privado y retirada durante análisis |
| Expediente académico | Programas, matrícula, resultados e historial; CSV con preview/aplicación idempotente | API e integración académica ficticia; paginación/filtros en servidor |
| Solicitudes y aprobaciones | Trámites, observaciones/subsanación, revisión/aprobación separadas e historial | Ciclo académico completo en navegador y API |
| Documentos | Plantillas versionadas, PDF/QR, adjuntos, hash de bytes, emisión idempotente, revocación y reemplazo | Archivo genuino, integridad, flujo CMS de prueba y regresión |
| Verificación pública | Consulta por código/QR, estado y reemplazos, comprobación del archivo y firma mostradas por separado | Navegador escritorio/móvil y API pública |
| Reportes y notificaciones | PDF/Excel filtrados, estadísticas institucionales/globales, bandeja privada y outbox con reintentos | Descargas legibles, filtros, permisos y avisos de solicitud |
| Web | Landing clara, panel lateral izquierdo, módulos por permiso, errores/skeleton, búsquedas y editor de estilos según colores con vista previa | ChromeHeadless y Playwright desktop/Pixel emulado |
| Android | Cliente Flutter para estudiante e institución/superadmin, recuperación MFA, permisos, perfil/expediente, QR y descarga nativa | Análisis, 35 pruebas y APK 0.3.0 firmada publicada; teléfono físico pendiente |
| Operación | Docker aislado, readiness, Flyway V1–V24, CI, respaldos cifrados y roles PostgreSQL separados | Arranque, restauración aislada y comprobaciones de privilegios/salud; V24 añade recuperación MFA |

Las pruebas usan datos ficticios y no reemplazan la aceptación de una institución.
La APK no pretende tener paridad con todas las pantallas de administración web.
La auditoría mantiene el esquema, arquitectura y funcionalidades existentes.

## Trabajo técnico de esta entrega

Se implementaron audiencia JWT, inactividad de sesión, límite de envío del bearer,
JSON acotado, validación real de archivos y logos pequeños, cuotas por operación,
eliminación de N+1, deduplicación de solicitudes, paginación global, compresión,
caché segura, registros de acceso sin datos privados, dependencias actualizadas,
escaneo de secretos/dependencias/imágenes y CodeQL con evidencias. Los resultados
reales se registran en [TEST_RESULTS](testing/TEST_RESULTS.md), con su SHA y alcance.

## Qué sigue pendiente y por qué

| Pendiente | Estado y dependencia real |
|---|---|
| Correo externo | La outbox y Mailpit funcionan; falta proveedor/remitente autorizado y su configuración privada. |
| Firma reconocida y custodia | CMS funciona con certificado de prueba marcado. Faltan certificado/autoridad institucional, política de confianza, revocación/TSA y custodia. |
| Blockchain real | Puerto de desarrollo disponible, sin transacción pública. Faltan red/gobernanza/RPC/wallet autorizados. No se inventa confirmación de cadena. |
| Gemini/push | OCR local operativo. Resúmenes Gemini y notificación push requieren proyectos/accesos externos; la bandeja interna sí funciona. |
| Responsables de recuperación MFA | El flujo con dos superadministradores está implementado y probado. Falta designar dos revisores reales con MFA (otros dos si recupera un superadmin) y su procedimiento de comprobación de identidad. |
| Continuidad comercial | Ensayo de pérdida total en otro host, custodia externa, collector/RUM/alertas y carga sostenida de volumen representativo. |
| Integraciones académicas de terceros | Importación CSV disponible; un conector directo depende del sistema que seleccione la institución. |
| Piloto y teléfono físico | Falta institución, responsables, formatos aprobados y aceptación real; emulación/CI no equivalen a ese ensayo. |

Hay una demo AWS existente, sin dominio propio. El incremento fue compilado y desplegado tras la autorización del usuario,
con respaldos cifrados y comprobaciones posteriores. No se crearon nuevos recursos
ni se contrataron servicios externos. Un dominio comercial
no es requisito para presentar la demo universitaria; su URL temporal debe tratarse
como tal. No se llama «producción terminada» a una demostración con datos ficticios.

Ver [OPERATIONS](infrastructure/OPERATIONS.md),
[DATABASE_REVIEW](database/DATABASE_REVIEW.md) y
[ROLLBACK_GUIDE](changes/ROLLBACK_GUIDE.md) antes de aplicar cambios al servidor.
