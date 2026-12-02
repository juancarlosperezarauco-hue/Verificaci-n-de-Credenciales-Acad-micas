# Superadministradores y preparación del sistema

## Incorporar revisores reales

1. Ingresar en **Superadministración → Mis sesiones** y activar MFA en la cuenta inicial. Guardar sus diez códigos de respaldo fuera del equipo.
2. Abrir **Superadministradores**. Para invitar se requiere una sesión verificada con MFA, contraseña actual y un código TOTP nuevo. Si acaba de utilizar el código para iniciar sesión, esperar el siguiente.
3. Comprobar la identidad de la persona por un canal independiente. Registrar nombre y correo, confirmar esa comprobación y crear la invitación.
4. Compartir el código privado únicamente con esa persona por un canal seguro. La pantalla solo lo muestra una vez. Compartir por separado la dirección `/superadmin/activate`, sin incluir el código en la URL.
5. La persona pega el código, elige una contraseña y vincula su propio autenticador. La cuenta permanece inactiva hasta que confirma la contraseña y un TOTP válido. Después guarda los nuevos códigos de respaldo e ingresa.
6. Mantener al menos **tres** personas activas con MFA: cuando una pierde ambos respaldos, las otras dos pueden revisar su recuperación. Dos cuentas en total no bastan para recuperar a uno de los revisores.

La invitación vence a las 24 horas; la preparación del autenticador vence a los 10 minutos o antes si vence la invitación. Cinco confirmaciones fallidas revocan la invitación, incluso si se genera otro QR. Repetir la invitación al mismo correo renueva únicamente una cuenta pendiente: invalida el código anterior y nunca reemplaza una cuenta ya activada.

Desactivar cierra las sesiones de esa persona. No se permite cambiar el estado de la cuenta propia ni habilitar directamente una invitación pendiente. Reactivar no restaura sesiones revocadas. Estos usuarios son globales: no se cambia el rol de estudiantes ni de empleados institucionales.

## Preparación para el piloto

`/superadmin/readiness` consulta agregados de revisores, organizaciones, certificados de firma y cola de correo. Solo puede acceder superadministración. No expone claves, destinatarios, rutas privadas ni direcciones internas.

**Configurado** significa que existen parámetros; no acredita entrega de correo, disponibilidad del proveedor, confianza PKI, restauración externa, uso en teléfono físico ni aceptación institucional. El panel no realiza llamadas a proveedores al abrirlo. Blockchain y push permanecen pendientes mientras no exista su integración real.

## Correo personal Gmail

Preparación local, sin enviar mensajes:

```powershell
./scripts/prepare-gmail.ps1 -Sender persona@gmail.com
```

El archivo se crea fuera del repositorio, por defecto en el perfil del usuario, dentro de `.codex/private/credenciales-mail/gmail.env`. Completar `SMTP_PASSWORD` únicamente en ese archivo con una contraseña de aplicación. No utilizar la contraseña habitual de Google, pegar credenciales en el chat ni subir el archivo a Git.

Google requiere verificación en dos pasos para generar contraseñas de aplicación: [documentación de Google](https://support.google.com/mail/answer/185833). Algunas cuentas no ofrecen esta opción; en ese caso se necesita otro proveedor o integración OAuth antes de activar correo.

En el servidor, el administrador debe instalar la configuración de forma privada en `/etc/credenciales/smtp.env`, archivo regular, sin enlaces simbólicos y con permisos `0600`. El transporte de las credenciales debe ser cifrado; no incluirlas en texto ni codificadas en base64 en comandos registrados de Systems Manager. El archivo debe contener `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` y `SMTP_FROM`.

Los scripts de arranque conservan automáticamente `compose.smtp.yml` cuando existe ese archivo protegido. Para Gmail se utiliza `smtp.gmail.com:587`, STARTTLS obligatorio y validación de identidad del servidor. El modo autenticado rechaza configuraciones incompletas o sin TLS y bloquea destinatarios de dominios reservados de pruebas. No usar este Gmail como remitente masivo ni asumir que entrega real está activada por haber preparado el archivo.

Antes del piloto: comprobar conectividad y autenticación, verificar remitente y enlaces públicos y realizar una prueba de registro con un destinatario que haya solicitado participar. La cuenta y sus límites se administran en Google.
