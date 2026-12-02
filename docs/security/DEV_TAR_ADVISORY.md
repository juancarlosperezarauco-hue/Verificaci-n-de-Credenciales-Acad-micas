# Condición temporal del extractor de archivos de las herramientas web

**Cerrada el 02/12/2026.** Se retiró Angular CLI completo y su cadena `pacote`/`node-gyp`/`tar`; compilación, pruebas y servidor utilizan el lanzador oficial `@angular-devkit/architect-cli` 0.2003.42 y conservan los builders de Angular 20. La auditoría actual informa cero hallazgos y bloquea todos los altos/críticos, sin la excepción descrita abajo. Node 24 se utiliza en el equipo, la imagen de compilación y CI, conforme a los requisitos de la biblioteca QR instalada. El texto siguiente documenta la decisión histórica del 01/12/2026 y ya no describe la política vigente.

El 01/12/2026 npm comenzó a clasificar GHSA-25mm-r35j-6hgm como alta en tar 7.5.22,
usado solo por las herramientas de desarrollo. La biblioteca sigue sin parche en
esta rama. No se afirma que un audit bruto esté limpio ni se oculta el hallazgo.

El [aviso del autor](https://github.com/isaacs/node-tar/security/advisories/GHSA-25mm-r35j-6hgm)
afecta la extracción con stream síncrono. Los consumidores instalados, pacote
21.5.1 y node-gyp 12.4.0, usan extracción asíncrona. La versión 8 cambia las API de
streams/sync y no puede imponerse a esos consumidores: ver
[cambios de versión 8](https://github.com/isaacs/node-tar/releases/tag/v8.0.0).

Se ensayó también 7.5.21 en un directorio temporal privado: el stream síncrono no
finalizó ante un enlace inválido. Se descartó ese retroceso pese a que el rango
publicado en npm no lo marca. No se mantiene una versión anterior para silenciar
el informe ni se fuerza una actualización mayor incompatible.

`npm run audit:security` conserva ambos informes npm completos, el general y el
de producción, en `frontend/security-results/npm-audit.json`, subido como artefacto
de CI. Solo considera condicional este aviso exacto hasta **15/12/2026**, si se
cumplen todos los controles:

- ninguna dependencia de producción presenta hallazgos;
- tar 7.5.22 existe únicamente como dependencia de desarrollo;
- sus únicos consumidores son las dos versiones anteriores;
- sus fuentes de extracción coinciden exactamente mediante SHA-256 con las
  revisadas (paquete npm, finales de línea normalizados);
- no aparece otro aviso ni un hallazgo crítico para tar.

Cualquier cambio, vencimiento, error de red o hallazgo alto/crítico adicional
bloquea el control. Las pruebas verifican esos rechazos. No se agregan flags para
omitir comprobaciones. Las diez moderadas de herramientas siguen visibles.
Revisar de nuevo antes del vencimiento o de introducir extracción síncrona,
actualizar consumidores o aceptar archivos en un nuevo módulo. La aplicación web
compilada no incluye tar; las cargas del backend siguen sus validadores Java.
