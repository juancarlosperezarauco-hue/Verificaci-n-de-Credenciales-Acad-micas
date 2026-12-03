# Credenciales académicas para Android

Flutter 3.50.0 / Dart 3.14.0. Versión 0.4.1 para estudiantes, instituciones y sus
equipos; también admite administración global con SUPER_ADMIN. STUDENT sigue
siendo una identidad global y no un trabajador del tenant.

Pruebas guiadas está disponible desde el acceso y el menú. Muestra versión instalada,
fabricante/modelo y Android/API sin IMEI, serial ni identificadores. Permite comprobar
conexión pública y registrar seis resultados manuales de instalación, QR, selección,
PDF, permisos y red; el diagnóstico automático no los aprueba. El informe local se
puede copiar o guardar como JSON y no contiene cuentas, tokens ni documentos. Se
conserva mientras la pantalla permanezca abierta; expórtalo antes de salir.

Estudiante: alta solo con correo y contraseña; perfil posterior con documento,
fecha, país y región; fotografía; código propio y autorizaciones; CI frente y
reverso con consentimiento; expediente con filtros y guardado PDF; solicitudes
con adjuntos y notificaciones; recuperación, cambio de contraseña y correo.

Institución: registro general, acceso con identificador de organización y MFA,
panel, estudiantes por código, programas y matrículas, revisión y aprobación
independientes, credenciales con PDF/firma/emisión/revocación, logo, colores,
representante, documento institucional y administración de equipo/roles.
SUPER_ADMIN consulta organizaciones y cambia su estado con motivo y confirmación.

La recuperación de MFA después de perder autenticador y respaldos requiere dos
superadministradores distintos. El titular abre el caso tras confirmar la contraseña,
conserva su código privado en almacenamiento seguro del dispositivo y confirma un
nuevo TOTP después de la aprobación. Los revisores usan una sesión verificada con
MFA y confirman su propia contraseña e identidad comprobada por un canal independiente.
El código privado, contraseñas y QR no se incluyen en URLs ni diagnósticos.
Los respaldos nuevos deben guardarse antes de ingresar con la sesión recuperada.
El alta de MFA de un revisor sigue disponible en Seguridad y sesiones de la web.

La interfaz muestra acciones según `/api/access/me`; el backend impone siempre
los permisos, el aislamiento y las transiciones. Las organizaciones pendientes
solo pueden completar sus datos e imagen institucional.

El estudiante puede elegir hasta 200 certificados, filtrarlos por institución/año/tipo y
compartir una selección fija por QR. Los enlaces tienen vigencia opcional, renovación
y revocación. El destinatario ve solo esa selección y puede guardar/comparar cada PDF,
sin acceder al perfil personal. El menú nativo permite compartir el enlace y guardar el
QR como PNG con margen blanco. Los documentos nuevos no se añaden automáticamente.

La verificación pública incluye lectura QR y comparación del PDF con su hash y
firma registrados. Los QR solo aportan el código: nunca abren su URL ni envían
el token a un servidor leído de la cámara.

Desde PowerShell 7, en la raíz del repositorio:

    ./scripts/setup-mobile.ps1 -Flutter C:/ruta/flutter/bin/flutter.bat
    cd mobile
    flutter analyze
    flutter test
    flutter build apk --debug --dart-define=API_BASE_URL=http://10.0.2.2:18080
    flutter run --dart-define=API_BASE_URL=http://10.0.2.2:18080

El emulador usa 10.0.2.2 para acceder al backend local. Producción exige API HTTPS.
En un teléfono físico se utiliza el servidor HTTPS desplegado. Desde el acceso o
el menú lateral, «Servidor de la plataforma» permite actualizar la dirección si
cambia el enlace temporal de AWS. Cambiarla elimina primero la sesión anterior.
La aplicación no contiene secretos de IA, MinIO ni firma institucional. No se
respaldan sus datos mediante Android Auto Backup. El usuario elige dónde guardar
sus PDFs; esos archivos no se borran al cerrar sesión.

La preparación genera el proyecto Android oficial con la versión de Flutter fijada
y aplica las fuentes nativas mantenidas en platform/android. No reescribe lib/.
Una compilación release requiere android/key.properties y un keystore privado;
el script evita firmar silenciosamente publicaciones con la clave debug.
La configuración mantenida usa ApplicationExtension y el DSL/Kotlin integrado
de AGP 9. Las tareas release dependen de una validación de la clave privada;
CI comprueba tanto el APK debug como el rechazo de una publicación sin clave.
El APK de CI está configurado para el emulador local (10.0.2.2:18080);
para un teléfono físico se debe compilar con la URL HTTPS de la API accesible.
## Crear una APK firmada para instalación directa

No se necesita Play Store ni comprar un dominio. La firma Android de instalación
es independiente de la firma digital de los certificados académicos.

Guardar el keystore y sus cuatro propiedades fuera de Git:
`storeFile`, `storePassword`, `keyPassword`, `keyAlias`.
`storeFile` debe apuntar al archivo privado y usar barras `/` en Windows.
El script usa temporalmente las propiedades y las retira al terminar; conserva
un `android/key.properties` previo si ya existía.

```powershell
./scripts/build-mobile.ps1 `
  -Flutter C:/ruta/flutter/bin/flutter.bat `
  -ApiBaseUrl https://tu-servidor-de-pruebas.example `
  -SigningProperties C:/ruta-privada/android/key.properties
```

Ejecuta análisis, pruebas y compilación release. La entrega contiene la APK y
su SHA-256 en `.local-backups/deliveries/android/`, fuera de Git. `-Mode debug`
permite preparar una compilación de pruebas, también con URL HTTPS.

También existe el workflow **Build unsigned Android package**. Compila y prueba
en GitHub con el endpoint HTTPS indicado; no recibe claves de publicación.
Su artefacto es deliberadamente **sin firma** y requiere firmarse en el equipo
del propietario antes de distribuirlo:

```powershell
./scripts/sign-mobile.ps1 -UnsignedApk C:/descargas/app-release.apk `
  -SigningProperties C:/ruta-privada/android/key.properties `
  -OutputApk C:/descargas/credenciales-academicas.apk
```

Valida el identificador de aplicación y la firma con Android Build Tools y
genera su huella SHA-256. La excepción de ensamblado sin clave requiere la
propiedad explícita `credentialUnsignedBuild=true`; las publicaciones locales
normales y la CI de verificación mantienen el rechazo por clave faltante.

## Comprobar la entrega

1. Instalar el archivo `.apk` en Android, habilitando la instalación desde la
   aplicación que abre el archivo cuando Android lo solicite.
2. Acceder como estudiante o elegir «Institución y equipo» e indicar el slug.
3. Confirmar que el estudiante nunca ve datos privados del tenant y que un rol
   personalizado solo ve los módulos de sus permisos.
4. Probar perfil, autorización, CI, solicitud con adjunto, revisión por una
   persona y aprobación por otra; generar, firmar, emitir y descargar el PDF.
5. Escanear el QR y comprobar un PDF original y otro alterado; revocar y volver
   a consultar el estado público.
6. Cerrar la sesión, reabrir y comprobar el cambio de cuenta.

El entorno universitario usa Mailpit para los enlaces de correo y puede usar
certificados de firma de prueba. Aún se debe validar cámara y selector con un
teléfono físico del usuario. La administración avanzada (plantillas, custodia de
certificados reales, auditoría, reportes e importación masiva) permanece en la web.
Ver el contrato y alcance en [MOBILE_V1](../docs/MOBILE_V1.md).

El código nativo que conserva `setup-mobile.ps1` está en `platform/android/`.
Los cambios en métodos nativos deben mantenerse también en el árbol Android preparado.
