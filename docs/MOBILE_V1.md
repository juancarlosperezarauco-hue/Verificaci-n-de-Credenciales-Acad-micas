# Android: estudiantes e instituciones

Alcance autorizado: una aplicación Flutter nativa para los dos públicos. Se
reutiliza la API existente; no se duplican identidades, organizaciones, permisos
ni migraciones. La aplicación no sustituye la administración avanzada web.

## Contratos y separación de acceso

Vista de diplomas con zoom, páginas y descarga separada: [contrato Android PDF](MOBILE_PDF_CONTRACT.md). El QR individual mantiene el PDF privado; la selección compartida habilita únicamente los documentos autorizados por el estudiante.

- Estudiantes: `/api/auth/student/*`, `/api/me/*`.
- Instituciones: `/api/auth/login` con identificador de organización;
  `/api/access/me` confirma rol y permisos antes de guardar la sesión.
- SUPER_ADMIN: acceso independiente `/api/auth/platform/login`, organizaciones
  globales. No tiene un tenant ni acceso implícito a expedientes privados.
- MFA institucional: el desafío se mantiene únicamente en memoria y se confirma
  en `/api/auth/mfa/verify` antes de crear una sesión local.
- Los IDs de tenant y los permisos nunca se envían como autorización elegida por
  el cliente. El backend sigue imponiendo aislamiento, estados y separación de
  revisor/aprobador. La interfaz oculta acciones no autorizadas.
- Datos de sesión en Android Keystore mediante Flutter Secure Storage; nunca se
  guardan contraseñas. Cierre y expiración eliminan la sesión local.

## Módulos de esta entrega

Estudiante: alta con correo/contraseña, acceso, recuperación, perfil editable,
código propio, autorizaciones por institución, fotografía y CI frente/reverso,
expediente y descarga PDF, solicitudes académicas con adjuntos, notificaciones
y verificación pública por código/QR con comparación de PDF.

Institución: acceso y MFA, registro general, panel, estudiantes autorizados y
vinculación mediante código, programas y matrículas, solicitudes con revisión y
aprobación, creación de credenciales, generación PDF, firma, emisión y revocación,
datos institucionales, logo y colores, documento de verificación, revisión de CI
y administración de equipo/roles según permisos.

Plataforma: consulta y cambio de estado de organizaciones, con motivo y
confirmación. Se respetan las transiciones que devuelve el servidor.

## Entorno y entrega

La APK se conecta por HTTPS al mismo servidor que la web. El acceso público
temporal de la demostración puede cambiar; la pantalla de servidor permite
actualizarlo sin recompilar y cierra la sesión antes de cambiar de origen.
Un QR escaneado nunca puede cambiar ese servidor ni recibir un token.

Se entregará APK firmada para instalación directa, sin requerir Play Store ni
dominio comprado. La clave privada permanece fuera del repositorio. La descarga
en la landing se activa después de firmar, verificar y publicar el archivo real,
según la autorización posterior del usuario para añadir ese acceso.

Pendientes externos: entrega real de correos (el entorno de demostración usa
Mailpit), certificado institucional de producción y pruebas de cámara/selector
de archivos en el teléfono del usuario. Firma de prueba identificada como tal.
