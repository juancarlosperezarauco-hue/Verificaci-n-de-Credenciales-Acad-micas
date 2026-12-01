# Editor de identidad institucional

El módulo Imagen institucional (`/institution`) admite nombres de hasta tres
colores en español y códigos HEX de tres o seis dígitos. Ejemplo: «azul marino,
blanco y dorado, clásico». Sin texto utiliza los tres colores del formulario.

El asistente genera tres propuestas locales: moderna, clásica y minimalista. Si
solo se indica un color deriva tonos complementarios claros/oscuros; los colores
expresamente indicados se conservan en su orden. No se requiere una clave de IA.
Ante un color desconocido solicita corregirlo, sin simular una respuesta de Gemini.

Elegir una propuesta cambia el borrador y permite ver el portal o un certificado
ilustrativo. La vista del certificado no reemplaza la plantilla PDF académica.
La publicación ocurre únicamente con «Guardar identidad visual», mediante el
PATCH institucional existente, protegido por `ORGANIZATION_UPDATE`. No cambia el
contrato de API ni añade migraciones. «Restablecer cambios» recupera lo guardado.

Al guardar se actualizan el portal, menú, acciones y estilos de la organización.
Las vistas previas no alteran el portal activo antes de guardar. Los textos de
botones y enlaces usan colores derivados con contraste mínimo de 4.5:1 sobre sus
fondos previstos. Las propuestas y colores se renderizan como datos, sin generar
HTML ni aceptar CSS arbitrario. El asistente no transmite información a terceros.

Pruebas: motor de paletas/contraste, componente y selección explícita; aceptación
Playwright de guardar/recargar y aislamiento entre dos instituciones, escritorio
y móvil emulado. El backend conserva la autorización multitenant existente.
