# Validación de prioridades 1–5 — 03/12/2026

Se continúa sobre main `460157a`, sin reconstruir tenants, estudiantes globales, permisos ni recuperación MFA.

## Entrega técnica

1. Android: pantalla de pruebas guiadas, datos reales de versión instalada/modelo/Android sin identificadores del dispositivo y comprobación de conexión. Los resultados de cámara, PDF, red y QR los indica la persona; nunca se marcan aprobados automáticamente. Informe copiable sin cuentas, tokens, enlaces compartidos ni documentos.
2. Correo: conservar el probe TLS/autenticación sin envío por defecto. Añadir un envío de prueba explícito, únicamente del remitente a su propio Gmail configurado; registrar aceptación SMTP por separado de recepción en bandeja. No activar Gmail mientras falte su configuración privada. No introducir contraseñas en chat/Git ni enviar a los correos ficticios del ensayo.
3. MFA: mantener el flujo existente y corregir el panel para que tres cuentas con MFA se consideren configuradas, sin atribuir identidad independiente/aceptación humana. Las tres personas propuestas y el responsable del piloto se registran fuera de Git. Cada una activa su autenticador y confirma participación.
4. Piloto: guía web con escenarios ordenados, resultados pendientes/aprobados/fallidos/bloqueados indicados por quien realiza el ensayo y exportación de un informe sin datos privados. No constituye una aprobación institucional ni prueba automática. Se conservan los ensayos con datos ficticios en audit; no se alteran cuentas/credenciales existentes de la demo para fabricar evidencia.
5. Certificados: utilizar las cinco plantillas y la vista previa existentes, añadir una revisión guiada de nombre institucional, logo, firmante/cargo, fechas, distribución, QR y firma. Los formatos y la conformidad oficial dependen del responsable institucional; no se inventan cargos ni acreditaciones.

## Contratos

- No se necesitan migraciones ni APIs nuevas para los informes: son comprobaciones locales indicadas por la persona. No otorgan roles, no aprueban recuperación MFA ni autorizan emisiones.
- Ruta web `/pilot/validation`, disponible sin cuenta, con enlaces a los módulos existentes protegidos por sus permisos. Sus resultados son de la sesión de prueba y el informe identifica su origen como `USER_REPORTED`.
- Ruta Android `/validation`, pública. Método nativo `diagnostics` del canal existente devuelve únicamente fabricante/modelo, Android/API y versión/código de la aplicación. Sin IMEI, serial, ID Android, correo, usuario ni permisos nuevos.
- El probe Gmail mantiene `messageSent=false` por defecto. `--send-test` es una elección explícita; solo permite el mismo remitente/destinatario privado y mantiene `deliveryVerified=false` hasta recepción confirmada por la persona.

## Criterios de cierre

No se declararán aceptados los cinco puntos mientras falten contraseña de aplicación Gmail/recepción real, activación individual de los tres responsables, prueba física de la APK nueva y revisión del piloto/certificados. Las pruebas de compilación, API, navegador y simulación se registran separadas de esas acciones humanas.
