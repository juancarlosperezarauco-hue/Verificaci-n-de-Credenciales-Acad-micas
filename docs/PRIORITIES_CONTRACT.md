# Contrato de cierre de prioridades

Fecha: 2026-12-01. Se conserva la arquitectura y Flyway V1–V23.

## Autenticación HTTP

- Una API protegida responde **401**, JSON `code=AUTHENTICATION_REQUIRED`,
  `WWW-Authenticate: Bearer` y `Cache-Control: no-store` si falta una sesión válida.
  Incluye tokens vencidos, revocados y cuentas desactivadas. No revela la causa.
- Una sesión válida sin el permiso requerido sigue recibiendo **403**. No se cierra
  por errores de permisos, conexión, límites de uso ni fallos de un proveedor.
- Web y Android descartan la sesión únicamente cuando el 401 corresponde al bearer
  de su sesión actual, al API privado del servidor configurado y al código
  `AUTHENTICATION_REQUIRED`. Un 401 por contraseña actual incorrecta al cambiarla
  no cierra una sesión válida. Una respuesta
  tardía de una sesión anterior no puede cerrar una cuenta nueva.
- La web regresa al ingreso del tipo de cuenta con `reason=expired`; Android
  muestra un aviso en el ingreso. Se requiere autenticarse otra vez, sin reintentos
  automáticos de escrituras ni almacenar formularios o documentos privados.
- Login, MFA y verificación pública conservan sus contratos; sus fallos no deben
  cerrar otra sesión existente.

## Separación de privilegios PostgreSQL

Se añade una operación explícita, ensayada sobre una restauración aislada, para
separar `credentials_migrator` (propietario de objetos y Flyway) de
`credentials_app` (DML únicamente). La cuenta administrativa de PostgreSQL queda
para operación, sin utilizarse desde el backend. La operación no elimina datos ni
modifica migraciones existentes; requiere respaldo cifrado, comprobaciones de
pertenencia/privilegios y reversión de configuración si falla el arranque.

## Aceptación y dependencias externas

Un piloto con datos ficticios valida técnicamente el ciclo completo y aislamiento;
no sustituye aceptación institucional. Pruebas emuladas no sustituyen cámara,
archivos e instalación en un Android físico. Correo externo, certificados de una
institución, RPC/wallet, Gemini y Firebase necesitan cuentas/configuración privadas
antes de poder declararse operativos. No se inventan envíos ni confirmaciones.
