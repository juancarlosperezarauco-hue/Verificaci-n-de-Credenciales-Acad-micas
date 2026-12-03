# Cierre de prioridades 1–5 — 03/12/2026

Se continúa sobre main `743d7d2`, conservando tenants, identidad global y RBAC. La UAGRM fue indicada por el propietario como institución prevista para el piloto; esto no acredita aprobación de la universidad ni designa responsables. La prueba Android será realizada por el usuario desde su teléfono. El remitente Gmail está identificado, pero todavía falta su contraseña de aplicación privada.

## 1. Correo

Preparar verificación de conexión SMTP autenticada sin enviar mensajes ni exponer credenciales. Conservar configuración fuera de Git, STARTTLS obligatorio y verificación del servidor. Activar en AWS únicamente cuando el propietario complete el archivo privado; transporte cifrado, copia protegida, egress mínimo necesario y prueba de autenticación. La entrega real se comprueba con un destinatario participante, no con direcciones ficticias. Una conexión SMTP correcta no equivale a recepción del correo.

## 2. Revisores

La invitación y recuperación con dos revisores ya existen. Mejorar el acceso a las instrucciones de MFA y registrar responsables sin inventar nombres/correos. El titular y cada revisor vinculan su propio autenticador; no se genera ni custodia su segundo factor por el agente. Se requieren tres personas con MFA para poder revisar la recuperación de un superadministrador.

## 3. Piloto

Preparar un recorrido ejecutable y una ficha de aceptación para la UAGRM: alta/aprobación institucional, identidad global compartida entre dos instituciones, permisos, matrícula, solicitud, observación/subsanación, aprobación independiente, PDF/QR, descarga, verificación de bytes/firma, corrección y revocación. Los ensayos automatizados usan instituciones y personas ficticias en el entorno aislado. El resultado automático y la aceptación humana se registran por separado. La ficha no contiene contraseñas, tokens ni documentos de identidad.

## 4. Plantillas

Añadir `POST /api/institution/templates/preview` para generar un PDF de muestra desde un borrador sin guardar plantillas ni credenciales. Requiere `TEMPLATE_MANAGE` dentro del tenant activo y respeta el ámbito de `previousVersionId` si se envía. Cuerpo: `template` con el contrato existente de creación, más `studentName`, `programName` y `documentTitle`, acotados y usados únicamente en memoria. No se aceptan tenantId ni identidad real como autorización. El PDF utiliza el logo/colores del tenant, marca **MUESTRA - SIN VALIDEZ**, no se firma, no se almacena y nunca habilita una emisión. Respuesta privada `no-store` con descarga segura.

La previsualización de versiones guardadas conserva su endpoint GET y contratos. Se limita la frecuencia de muestras por usuario/tenant. Añadir modelos editables para los cinco tipos existentes, probar datos extensos y caracteres españoles y mejorar contraste de textos en PDF sin modificar documentos ya emitidos. Comprobar que los PDFs completos caben en una página y renderizarlos para inspección visual antes de entregar muestras.

## 5. Android físico

La APK 0.3.0 firmada ya está publicada. Comprobar paquete/versión/enlace y preparar un recorrido manual para estudiante e institución: login, sesión/MFA, perfil, QR/cámara, PDF, denegación de permisos y pérdida/restablecimiento de red. No instalar automáticamente en otro dispositivo ni interpretar emulación, compilación o checklist vacío como prueba física aprobada. Los resultados los confirma el usuario en su teléfono.

## Entrega

Cambios en rama `codex/pilot-closeout`, commits pequeños, pruebas pertinentes, CI completa y revisión antes de integrar en main. Conservar datos y claves del despliegue y realizar respaldo previo. Los estados se informan como **implementado/probado automáticamente**, **configurado**, **pendiente de participación** o **aceptado por responsables**, con evidencia de cada uno. No se cerrarán los cinco puntos como aceptados mientras falten las acciones reales.
