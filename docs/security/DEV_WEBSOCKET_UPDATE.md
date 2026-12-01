# Actualización del transporte de pruebas — 01/12/2026

La nueva ejecución de npm audit detectó GHSA-37g9-w4hg-h9qr en la dependencia
transitiva `ws` de Karma/Socket.IO. Se conserva Angular 20 y se actualiza únicamente
el lockfile dentro de rangos compatibles:

- `socket.io-adapter`: 2.5.8 → 2.5.9.
- `ws`: 8.21.3 → 8.23.1, deduplicado con la dependencia de engine.io.

El adaptador anterior fijaba `ws` a `~8.21.0`; actualizar `ws` sin actualizar el
adaptador no eliminaba esa copia vulnerable. No se agregan overrides de versiones
mayores ni se rebaja el nivel del control de seguridad.

Resultado de npm audit tras resolver el lockfile: 0 críticas, 0 altas y 10 moderadas
en herramientas de desarrollo. Estas últimas mantienen su seguimiento existente.
La aplicación desplegada sirve archivos estáticos con Nginx; no ejecuta el servidor
de pruebas Karma ni un servidor WebSocket Node de la aplicación.

Referencia primaria: [aviso del mantenedor de ws](https://github.com/websockets/ws/security/advisories/GHSA-37g9-w4hg-h9qr).
