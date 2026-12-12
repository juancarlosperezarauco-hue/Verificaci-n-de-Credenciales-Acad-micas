# Cierre de demostración académica

Referencia de requisitos: «Sistema Inteligente para la Verificación y Trazabilidad de Credenciales Académicas mediante Blockchain e Inteligencia Artificial para la UAGRM», PDF aportado por el propietario, 63 páginas; SHA-256 `b9cceb552cbfad34acdea5186dddad1e1b7d3dd4f03814ba9c2602b939d5e563`. Se contrastaron la arquitectura y los módulos de las páginas 25–35. El documento distingue la demostración implementada y las fases futuras; esta matriz no equivale a aceptación institucional.

## Matriz de alcance y evidencia

| Requisito | Implementación / cobertura | Límite para la presentación |
| --- | --- | --- |
| Organizaciones y permisos | SUPER_ADMIN global; TENANT_ADMIN y roles por organización. `academic-cycle.spec.ts`, `platform-administrators.spec.ts` y pruebas de aislamiento del backend | No presentar la cuenta global como trabajador de una universidad |
| Estudiante único | Cuenta global, perfil y código de vinculación. `academic-cycle.spec.ts` | Compartir el código no permite editar el perfil desde otra organización |
| Actividades y emisión | Actividad, tipo de documento y estudiantes; exactamente dos modalidades: PDF automático o PDF individual adjunto. `activities.spec.ts`, `finished-certificates.spec.ts` | Conservar la revisión del documento antes de emitir; no reintroducir un asistente obligatorio |
| Firma de PDF | Importación PKCS12/PFX, custodia cifrada y validación de archivo/firmante. `SigningServiceTests`, `signing-import.spec.ts` | Autofirmado de demostración; certificado oficial, CA, TSA y OCSP/CRL no están acreditados |
| Verificación pública | Código/QR, estado del registro, institución, comparación de PDF y firma; se borra el resultado anterior al editar el código | Consultar el registro y comprobar los bytes son comprobaciones distintas |
| Revocación y reemplazo | Estado público actual, historial y conservación del documento original. `academic-cycle.spec.ts` | El anclaje blockchain no cancela una revocación |
| Selección compartida | Estudiante selecciona documentos; QR solo de lectura con expiración/revocación. `credential-sharing.spec.ts` y pruebas Flutter | No abre el perfil privado ni incorpora documentos futuros automáticamente |
| Auditoría y cifrado | Permisos en servidor, sesiones, MFA, bitácora protegida y AES para secretos/evidencias | Recuperación con revisores y aceptación del piloto requieren participantes reales |
| Android | Estudiantes e instituciones; consulta, selección compartida, PDF y cámara. `public_verification_test.dart`, `credential_sharing_test.dart`, `mobile_flows_test.dart` | Pruebas automatizadas no sustituyen cámara/selector/PDF en el teléfono físico |
| OCR e IA de diseño | Servicios separados; OCR apoya la revisión y Gemini depende de su configuración privada | No confundir diseño de certificados ni OCR de CI con detección de fraude académico |
| Blockchain | Contrato EVM de hashes, outbox y firmante privado, ensayo en cadena 31337. `AnchorProcessorTests`, pruebas reales Anvil y recibos de despliegue | No implementa NFT ERC-721/1155 ni acredita una red pública independiente |
| IPFS | Copia secundaria del PDF cifrada y recuperación con comprobación de integridad. `IpfsArchiveTests` | Kubo privado offline; no representa una red distribuida de alta disponibilidad |
| JSON-LD / VC | Exportación VC 2.0 con JWS RS256 y comprobación pública de firma/registro. `PortablePublicVerificationTests` | Atestación de la plataforma; continuidad de claves y URL necesaria |
| Redis | Caché cifrada, por tenant/revisión y TTL acotado; pruebas con Redis real | Su disponibilidad no implica conexión al Kárdex |
| Informix/UAGRM | Adaptador JDBC SELECT preparado, mínimo privilegio y consentimiento; pruebas aisladas | Bloqueado por acceso autorizado, vista acordada, TLS/red y permisos reales del DBA |
| IA estadística | Entrenamiento offline, inferencia JSON acotada y evaluación de holdout con matriz de confusión/métricas | Sin dataset institucional autorizado, evaluación independiente y aprobación; no activar con datos sintéticos |
| Rendimiento / infraestructura futura | Pruebas de carga auditadas y despliegue de demostración | RDS, VPN institucional, WAF, HA y las metas de toda la FICCT requieren validación/infraestructura propias |

## Ensayo antes de exponer

1. Abrir el enlace HTTPS desde un equipo y desde Android. Mostrar claramente qué institución y personas son ficticias.
2. Crear una actividad, elegir el documento y vincular los estudiantes por su código global.
3. Mostrar las dos modalidades de entrega en actividades de ensayo separadas.
4. Configurar un PFX de demostración en una organización de ensayo. Comprobar que una contraseña incorrecta no sustituye la firma vigente. No mostrar contraseñas, claves ni QR de MFA.
5. Generar o adjuntar, firmar, abrir el PDF final, confirmar la revisión y emitir. Descargarlo como estudiante.
6. Verificar el QR en otra sesión: registro emitido, PDF original coincidente y firmante comprobado. Comparar un archivo alterado y comprobar el rechazo.
7. Seleccionar certificados desde la cuenta del estudiante; abrir el QR compartido en otra sesión. Confirmar que no aparecen los documentos excluidos ni los datos privados del perfil. Desactivar la selección y volver a abrirla.
8. Mostrar una revocación de ensayo y su estado público. Conservar los documentos históricos.
9. En Android comprobar cámara real, permiso denegado, selector de PDF, descarga/apertura y recuperación tras perder conexión. Registrar modelo y versión de Android en la validación existente; no marcar casos como aprobados sin observación.

## Estado de pruebas y despliegue

Los workflows `verify.yml`, `advanced-integrations.yml` y CodeQL registran los resultados del commit exacto de cada entrega. El nuevo escenario de PFX utiliza claves efímeras creadas durante la prueba, una organización aislada y datos ficticios; nunca utiliza el certificado privado del propietario. Los resultados locales y recibos operativos quedan fuera de Git, y la PR enlaza los resultados finales.

La activación privada anterior se verificó en el servidor el 08/12/2026, sobre `3f84e3b26f6441cbff1162932f20eddc890b7843`, con recuperación de PDF, firma portable anónima, anclaje EVM y respaldo cifrado recuperable. Esto no certifica automáticamente la disponibilidad de un despliegue posterior. Las actualizaciones del servidor necesitan una sesión AWS vigente.

Al recrear servicios conservar `integrations.env`, `integration-keys/anchor.env`, `compose.integrations-runtime.yml` y los overlays existentes de correo, Gemini, documentos y roles de base de datos. El overlay privado de Anvil mantiene el binario nativo como PID 1, minería al recibir transacciones, confirmación 1 solo en la cadena local, estado persistente sin volcados de historial y límite de memoria 512 MiB. No regenerar claves, reiniciar el túnel ni borrar volúmenes durante una actualización.

No declarar «100 % de integración institucional» hasta cerrar Informix real, validación estadística y aceptación por responsables de la universidad. Una demostración académica funcional puede presentarse identificando explícitamente estas fases futuras.
