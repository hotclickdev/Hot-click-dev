# FORMULARIO DE CONSENTIMIENTO INFORMADO

## Plataforma HotClick

**Uso:** Este texto se integra junto a una casilla de verificación (checkbox) desmarcada por defecto en los formularios de registro y pasarela de pago.

**Archivo de implementación:** `RegisterPage.jsx` (paso 1) y `CheckoutPage.jsx`

---

## TEXTO DEL CONSENTIMIENTO

Al marcar esta casilla, manifiesto de forma libre, expresa, voluntaria e inequívoca que he leído la Política de Privacidad y los Términos y Condiciones de HotClick. Autorizo a HotClick para que recopile, almacene y trate mis datos personales para gestionar mi cuenta y mis compras. Consiento que mis datos de contacto y entrega (nombre, teléfono y dirección) se entreguen al comercio vendedor que debe despachar mi pedido, solo para coordinar y ejecutar la entrega y atender la garantía. Consiento también que mis datos sean transferidos y tratados fuera de Costa Rica por los proveedores de pago, correo, autenticación, almacenamiento en la nube y asistente de inteligencia artificial descritos en la Política de Privacidad, únicamente para esas finalidades. Sé que puedo ejercer mis derechos de acceso, rectificación, eliminación y oposición, o retirar este consentimiento, escribiendo a hotclick.cr@gmail.com, y que HotClick resolverá mi solicitud en un máximo de cinco (5) días hábiles.

---

## REQUISITOS TÉCNICOS DE IMPLEMENTACIÓN

1. La casilla debe estar **desmarcada por defecto** (unchecked).
2. El botón de envío del formulario debe quedar **deshabilitado** mientras la casilla no esté marcada.
3. El texto debe incluir hipervínculos a `/privacidad` y `/terminos`.
4. El estado del consentimiento debe registrarse como parte de la creación del usuario.
5. La fecha y hora del consentimiento otorgado debe almacenarse en la base de datos.
6. El consentimiento para comunicaciones comerciales y para cookies de analítica o publicidad es una casilla aparte, también desmarcada por defecto.

---

## BASE LEGAL

El mecanismo de consentimiento cumple con:

- **Ley N.° 8968**, artículo 5: consentimiento libre, específico, informado e inequívoco.
- **Reglamento Decreto N.° 37554-JP**: requisitos formales del consentimiento informado.
- **Ley N.° 7472 y su Reglamento**: información previa y ausencia de casillas premarcadas en el comercio electrónico.
