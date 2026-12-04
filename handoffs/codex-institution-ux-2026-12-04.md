# Reestructuración institucional — 04/12/2026

- Rama: `codex/institution-certificate-workflow`, desde main `5885bab74ac9c82f076c606f4a8fb11a19c8e2d3`.
- Resultado: recorrido de cinco pasos y cuatro métodos de certificado; biblioteca visual con editores separados; seguimiento con filtros y acciones compartidas. Preparación, revisión y emisión disponibles en el mismo recorrido, respetando los permisos existentes.
- Archivos: páginas y pruebas de `features/activities`, `features/templates`, `features/credentials`, casos de navegador de actividades/Word/PDF y pruebas del ciclo académico adaptadas al panel compartido.
- Componentes nuevos: `CertificateDesignPickerComponent` y `CertificateFlowSummaryComponent`. El panel `FinishedCertificatesComponent` sirve tanto a la actividad como al seguimiento y admite documentos generados/adjuntos.
- Contratos, endpoints y migraciones: se conservan. Se reutilizan generación, carga, firma, descarga y emisión; las claves de idempotencia de emisión se conservan entre reintentos. La preparación distingue también la actividad al elegir su clave local.
- Verificaciones: compilación Angular de aplicación/pruebas y producción; pruebas de permisos, métodos, filtros, revisión, firma e idempotencia; recorrido real de navegador hasta emisión; revisión visual en escritorio/móvil. El resultado final de CI y el commit integrado se registran en la PR de esta rama.
- Límites: la confirmación de revisión es una ayuda de interfaz ligada a la huella del PDF; el servidor mantiene la autoridad sobre permisos, estado, firma e integridad. Las miniaturas son orientativas. Gemini conserva su configuración y dependencia de disponibilidad externa. La APK publicada se mantiene sin cambios.
- Publicación: únicamente frontend después de aprobar CI, dado que backend, base de datos y servicio IA no cambian. Mantener el frontend anterior para reversión y comprobar el hash servido, rutas protegidas y salud de servicios.
