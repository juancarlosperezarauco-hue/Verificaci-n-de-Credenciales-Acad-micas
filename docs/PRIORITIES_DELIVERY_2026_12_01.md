# Cierre de prioridades e identidad visual — 01/12/2026

## Implementado y desplegado

La versión de aplicación en AWS corresponde a `main`
`6a7322bc1ea2265c59557064c8b82f6d37395ea0` (PR #13 y #14).

1. Editor institucional con sugerencias de colores escritos en español/HEX,
   estilos moderno/clásico/minimalista, vista previa local de portal/certificado,
   guardado explícito y restauración del borrador. Respeta permisos y tenant.
2. Contrato de sesión inválida HTTP 401 con código `AUTHENTICATION_REQUIRED`;
   permisos insuficientes permanecen en 403. Web/Android conservan sesiones ante
   fallos de red o confirmaciones de contraseña rechazadas y descartan respuestas
   tardías de sesiones anteriores. La web muestra el ingreso de su tipo de cuenta.
3. PostgreSQL en AWS utiliza `credentials_app` para DML y
   `credentials_migrator` para Flyway/propiedad. El guard de arranque valida mínimo
   privilegio. Los scripts de inicio/demo conservan la configuración. V1–V23 no
   cambian. La cuenta administrativa se conserva para operación/reversión.
4. Actualización de OpenSSL/libcrypto/libssl del runtime Alpine a 3.5.10-r0.
   Se aplica en ambas imágenes del backend, sin cambiar dependencias Maven.

El despliegue SSM `9d3eb4b8-2a6a-41df-b31d-0752dc266ea3` terminó correctamente.
Se creó un respaldo cifrado consistente de base/archivos/configuración y otro
de las nuevas claves de roles; ambos verificaron su checksum. Se conservaron
contenedores de PostgreSQL, MinIO y túnel, datos y archivos. Los valores secretos
permanecen fuera de Git/chat.

## Verificación

- Código funcional `6fb1977`: workflow 46719320632 completo en verde.
- Actualización de imagen `224e077`: workflow 46721957071 completo en verde;
  CodeQL 46721957107 y límites de despliegue 46721957180 aprobados.
- 187 pruebas backend con PostgreSQL, 139 Angular, 31 Flutter y 12 IA en imagen;
  18 pruebas de navegador en escritorio/móvil emulado. APK debug compilada.
- Ensayo de restauración PostgreSQL: DML del runtime en tablas nuevas, DDL del
  migrador, ocho operaciones privilegiadas denegadas y acceso por contraseña
  de ambos roles. Repetición idempotente sin rotar secretos.
- Revisión visual de la web compilada a 360/768/1440 px; guardado/recarga y modo
  de lectura. Aceptación con dos instituciones y separación de sus colores.
- Verificación pública posterior al despliegue: hash del JavaScript servido,
  cabeceras, ingreso real, búsqueda/paginación, menú, cierre y redirección por
  revocación de sesión en móvil. El postcheck del host confirmó salud, privilegios,
  23 migraciones, versiones OpenSSL y respaldos cifrados íntegros.

El escaneo conserva dos alertas críticas Spring condicionadas a funciones ausentes
(revisión antes de 2027-01-15). El aviso alto de setuptools en pip corresponde al
subconjunto sin el módulo vulnerable, con prueba de imagen y reporte crudo retenido.
Backend y frontend no tienen hallazgos altos en la ejecución 46721957071.

## Continuación

El incremento posterior implementó la recuperación con dos superadministradores
e incorporó la APK 0.3.0. El estado actual y los requisitos humanos están en
[MFA_ACCOUNT_RECOVERY](MFA_ACCOUNT_RECOVERY.md). Las listas de pendientes y la
versión APK que siguen describen el cierre inicial de esta entrega.

Se agrega el piloto sostenido descrito en
[MULTITENANT_PILOT](testing/MULTITENANT_PILOT.md), con informe propio de cada
ejecución. No se atribuyen a este piloto resultados de las ráfagas anteriores.

Pendientes reales: SMTP externo, firma institucional reconocida y custodia,
blockchain real, Gemini/Firebase/push, política y flujo humano para pérdida total
de factores MFA, teléfono físico, aceptación institucional, restauración en otro
host, alertas/recolector/RUM y volumen comercial representativo. La APK release
0.2.0 existente no se presenta como una publicación nueva de este incremento.
Continúan diez avisos moderados de herramientas npm y las revisiones condicionadas
documentadas. El editor de estilos funciona localmente sin una cuenta de IA.
