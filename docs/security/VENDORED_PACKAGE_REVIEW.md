# Revisión de CVE-2025-47273 en el subconjunto de pip

Estado: **No aplicable al subconjunto comprobado**, sin ocultar el resultado del
escáner. No se considera una actualización de la biblioteca vulnerable completa.

Trivy reporta una entrada alta `setuptools@70.3.0` con `AnalyzedBy: sbom` y otra
entrada independiente cuando existe una instalación completa. La primera procede
de `pip/_vendor/bom.cdx.json`. Cambiar la instalación global no cambia ese código
vendorizado; eliminar el SBOM o desactivar su analizador ocultaría otros componentes.
Esta entrega conserva ambos analizadores y el reporte original.

El mantenedor de Trivy explica que pip conserva únicamente pkg_resources de esa
versión de setuptools. CVE-2025-47273 afecta `setuptools/package_index.py`, que no
se distribuye en ese subconjunto. La revisión primaria está en
[Trivy discussion 11031](https://github.com/aquasecurity/trivy/discussions/11031),
y la política de vendorización en
[pip 26.3 README](https://github.com/pypa/pip/blob/26.3/src/pip/_vendor/README.rst).
El [aviso de setuptools](https://github.com/pypa/setuptools/security/advisories/GHSA-5rjg-fvgr-3xxf)
describe el módulo afectado y el parche 78.1.1.

`ai-service/tests/test_vendor_security.py` se ejecuta dentro de la imagen real de
CI y comprueba pip 26.3, SBOM 70.3.0, presencia de pkg_resources, ausencia del árbol
setuptools y package_index, y la política textual del proveedor. Si hay una
instalación independiente, exige que sea >=78.1.1. Una actualización de pip que
cambie esta estructura obliga a revisar la clasificación; no hay ignore general.

La salida `PIP_VENDOR_REVIEW` aporta el resultado sin datos privados. El JSON de
Trivy conserva la entrada alta y permite distinguirla de una biblioteca vulnerable
instalada completa. No se usa esta conclusión para aceptar otro CVE, versión,
paquete o código vendorizado sin revisión. Los resultados finales del test están
en TEST_RESULTS y el artefacto AI del workflow Verify.
