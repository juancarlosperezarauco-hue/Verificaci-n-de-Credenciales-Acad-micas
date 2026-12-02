# Frontend de credenciales académicas

Angular 20 y TypeScript 5.8. Node 24, requerido por la dependencia de lectura QR instalada. Se usan los builders oficiales `@angular/build` con el lanzador oficial `@angular-devkit/architect-cli` 0.2003.42. Las opciones y configuraciones permanecen en `angular.json`.

```sh
npm ci
npm start
npm test -- --no-watch --browsers=ChromeHeadless
npm run build
npm run audit:security
```

Para desactivar opciones booleanas con Architect, usar `--no-watch` en lugar de `--watch=false`. `npm start` sirve la aplicación y utiliza `proxy.conf.json`. La compilación de producción y sus archivos gzip se guardan en `dist/frontend`. Para recompilar automáticamente en desarrollo: `npm run watch`.

Para una configuración de Architect específica: `npm run architect -- frontend:build:development`. Las opciones se validan con los esquemas oficiales de cada builder. Los comandos de generación y de instalación de paquetes de Angular CLI no forman parte de las herramientas de este repositorio.

El lanzador completo `@angular/cli` se retiró el 02/12/2026 porque incorporaba `pacote`, `node-gyp` y una versión de `tar` con avisos de seguridad sin una actualización compatible. No se reemplazó `tar` por una versión con API incompatible. La aplicación conserva Angular 20 y los mismos builders de compilación, pruebas y servidor. La auditoría bloquea todos los avisos altos/críticos, también los de desarrollo; ya no existe excepción temporal para `tar`.
