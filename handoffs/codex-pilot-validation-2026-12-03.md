# Preparación del cierre de los cinco puntos — 03/12/2026

## Resumen

Guía web pública con 19 casos y Android con seis pruebas físicas, diagnósticos acotados y reporte JSON local. Los resultados son USER_REPORTED y no conceden aceptación institucional. El probe Gmail añade envío explícito únicamente al propio remitente y diferencia aceptación SMTP de entrega en bandeja. Tres cuentas MFA pasan a estado CONFIGURED: no acreditan tres personas ni un ensayo de recuperación.

Se conserva la arquitectura de organizaciones, identidad global estudiantil, selección compartida por QR y doble revisión MFA. No hay migraciones nuevas: V1–V26 siguen intactas. No hay endpoints nuevos; rutas web `/pilot/validation` y Android `/validation` y canal nativo `diagnostics`/`saveValidationReport`.

## Archivos

- `frontend/src/app/features/pilot/`: casos, guía y pruebas; rutas/navegación/panel de preparación enlazan la guía.
- `mobile/lib/features/validation/`, rutas/navegación/acceso, `pubspec.yaml`, README, `validation_test.dart` y ambas copias de MainActivity: diagnósticos, JSON por selector nativo y prueba pública sin bearer.
- `scripts/verify-gmail.py`, `scripts/tests/test_gmail.py`: prueba opcional del propio remitente y errores sin secretos.
- `PlatformReadinessController.java`, `PlatformAdminIntegrationTests.java`: configuración MFA separada de aceptación humana.
- `e2e/tests/pilot-validation.spec.ts`, documentación de contrato/avance y metadatos de descarga Android.

La lista exacta está en la PR 19.

## Verificación

Implementación Android compilada en Actions 47204516034 desde `1d03b6d00f0881993fd54bc4495bd78f9f0e5454`, análisis y 45 pruebas correctos. APK 0.4.1+5 firmada con el certificado existente; SHA-256 `e963f5229e88248a42814d43ed34ac444afec3d247f7703fd1f4995cc31632e2`.

Local: 171 pruebas Angular, producción/gzip; 45 Flutter y análisis sin observaciones; 20 pruebas backend enfocadas; Gmail 6 correctas y una omisión específica de permisos POSIX en Windows. Los dos nuevos recorridos de navegador pasaron a 1440 px y Pixel emulado después de hacer explícita la etiqueta accesible del selector. El primer CI pasó backend/PostgreSQL, Android, frontend, IA, seguridad y CodeQL, y detectó ese fallo de etiqueta en el navegador; no se integra esa ejecución fallida. La ejecución completa corregida y el commit final se registran en la PR antes de integrar.

Cinco muestras PDF ficticias renderizadas e inspeccionadas, una página por modelo, sin documentos reales ni aprobación institucional. Hay un paquete de revisión fuera de Git.

## Pendientes reales

El propietario confirmó que todavía no activó su MFA. Hay tres responsables propuestos en el plan privado, sin inventar autenticadores ni identidades. Falta configuración privada Gmail y recepción real; instalación y prueba positiva QR/PDF/red de 0.4.1 en teléfono; cargo y conformidad del piloto, logo y formatos oficiales. El ensayo automatizado usa datos ficticios. No se enviaron invitaciones externas ni correo real en esta entrega.

No se crean recursos AWS nuevos; actualización en la demo existente después de las pruebas y respaldo cifrado. El túnel temporal sigue siendo el de la presentación universitaria.

## Commits

`7cfa25f` contrato; `94f7f4d` probe y preparación MFA; `de62823` guía institucional; `1d03b6d` Android y reporte local. El commit final de integración, pruebas y despliegue se registra en la PR 19.
