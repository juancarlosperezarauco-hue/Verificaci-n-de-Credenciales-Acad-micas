# Asistente de certificados: transporte HTTP — 07/12/2026

La petición pública de propuesta devolvía 503 aunque la clave, el modelo y el servicio privado respondían correctamente. El cliente JDK intentaba negociar HTTP/2 mediante h2c contra Uvicorn/httptools, configurado para HTTP/1.1. El POST recibía 422 y se ocultaba detrás de la respuesta genérica del backend.

Se fija `HttpClient.Version.HTTP_1_1` únicamente en `CertificateAssistantClient`, manteniendo los límites de conexión/lectura, token de servicio, semáforo y prohibición de redirecciones. No cambian contratos, permisos, migraciones, Gemini ni datos.

Archivos: `backend/src/main/java/bo/edu/uagrm/credenciales/template/CertificateAssistantClient.java` y `backend/src/test/java/bo/edu/uagrm/credenciales/template/CertificateAssistantClientTests.java`.

La prueba de regresión utiliza un servidor HTTP real que rechaza Upgrade y verifica la disponibilidad, JSON completo con acentos, respuesta estructurada y autenticación interna. Falla antes de la corrección y pasa después. Además se reprodujo con el servidor nativo Uvicorn/httptools y el mismo DTO/middleware: 422 antes y 200 después; el proveedor se sustituye solo en ese ensayo local. La llamada real a Gemini desde AWS también devolvió una propuesta válida. Evidencias privadas bajo `.local-backups/assistant-*`.

Publicación: backend exclusivamente, con imagen anterior para reversión. Conservar configuración privada, servicios, MFA, instituciones, estudiantes y credenciales existentes. Validar la propuesta pública y su muestra PDF después de publicar. Commit integrado, CI y resultado del despliegue se registran en la PR correspondiente.

Referencia de comportamiento del cliente: [Java 21 HttpClient.Builder.version](https://docs.oracle.com/en/java/javase/21/docs/api/java.net.http/java/net/http/HttpClient.Builder.html#version(java.net.http.HttpClient.Version)). No garantiza disponibilidad futura del proveedor ni sustituye su control de cuota.
