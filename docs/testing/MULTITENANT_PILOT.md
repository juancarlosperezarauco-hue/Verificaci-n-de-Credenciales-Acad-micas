# Piloto sostenido con expedientes poblados

`scripts/load-tenant-pilot.mjs` añade una carga pausada de 60–120 segundos al
entorno descartable `credentials-v3-audit`. Rechaza otros destinos, exige la
confirmación `E2E_ALLOW_FIXTURES=isolated-audit`, comprueba la etiqueta real del
contenedor y solo utiliza cuentas ficticias `.test`. No permite indicar una URL
arbitraria ni accede a AWS o a la base principal.

## Datos y casos

- Tres instituciones y seis estudiantes con identidad global.
- Tres estudiantes compartidos por las tres instituciones, más uno exclusivo
  por institución: doce vínculos, sin duplicar las identidades compartidas.
- Tres programas, doce matrículas completadas y doce certificados PDF emitidos.
- Seis clientes HTTP: tres administradores y tres estudiantes exclusivos.
- Lectura institucional de estudiantes, credenciales y matrículas; lectura del
  expediente y matrículas personales; descarga privada de PDF; consulta pública.
- Intentos concurrentes de descargar un PDF de otra institución o de otro alumno:
  se exige el 400 privado genérico del contrato actual, sin devolver el documento
  ni sus datos. Es la misma respuesta que para un documento inexistente.

Se comparan todos los IDs con conjuntos esperados, se comprueban conteos,
paginación y `Cache-Control: no-store`, y se verifica el SHA-256 de cada PDF
descargado. Cada caso registra muestras, fallos, p50/p95/p99 y máximo. El piloto
falla si un caso tiene menos de cinco muestras, cualquier respuesta inválida o
p95 superior a 3000 ms. La preparación y el cierre de sesiones no se incluyen en
las latencias de lectura. Las sesiones sintéticas se cierran también si falla la
preparación.

La cadencia es como máximo una petición por cliente y segundo, con un tope global
de veinte consultas públicas por minuto. No se desactivan los límites del servidor
para obtener resultados favorables. En CI se ejecuta antes de las otras pruebas
de navegador y ráfagas públicas para respetar los presupuestos normales de uso y
el máximo de treinta altas por quince minutos.

## Ejecución

Después de levantar `compose.audit.yml` y ejecutar `e2e/seed.mjs`:

```powershell
$env:E2E_ALLOW_FIXTURES='isolated-audit'
$env:E2E_COMPOSE_ENV='../.local-backups/audit-compose.env'
Set-Location e2e
node ../scripts/load-tenant-pilot.mjs --seconds 60
```

Informe: `e2e/test-results/load-tenant-pilot.json`. El archivo solo contiene
estadísticas agregadas; no guarda contraseñas, tokens, nombres, CI ni bytes de
documentos. GitHub Actions lo publica como evidencia de la ejecución.

Es un piloto pequeño de lectura/descarga, con emisiones realizadas antes de medir.
No certifica 50–1000 usuarios, concurrencia de OCR/firma/emisión, tenants grandes,
desastre total, capacidad comercial ni aceptación de una institución real.
