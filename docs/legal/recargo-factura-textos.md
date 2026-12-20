# Recargo por factura de pedido no subida: redacción lista para publicar

Estado: redacción preparada, NO publicada. Los textos publicados hoy (Términos, sección de comisiones, `TerminosPage.tsx`)
describen la regla vigente: comisión del plan más 13 puntos para quien no acreditó su inscripción tributaria. Este texto
reemplaza esa regla y debe publicarse el mismo día que se enciende el interruptor `factura_recargo_enabled`
(Plataforma, Facturas de negocios, «Facturas de pedidos»). Publicarlo antes describiría una regla que todavía no aplica.

Dónde sustituir al encender el interruptor: `TerminosPage.tsx` (párrafo del recargo de 13 puntos), el Acuerdo de vendedores
(`docs/legal/acuerdo-vendedores.md`, cláusula de comisiones), `docs/legal/terminos.md`, `devoluciones.md` (ventana de 2 días)
y la página `/para-negocios` (planes y comisión).

## Comisiones

La comisión de cada plan se cobra igual para todos los vendedores: Emprendedor 10 %, PyME 7,5 % y Negocio Plus 6 %, sobre
el valor de los productos vendidos. Ya no se cobra por adelantado ningún recargo adicional a los vendedores sin inscripción
tributaria.

## Factura electrónica del comprador

El comprador puede pedir la factura electrónica de un pedido desde que se entrega y hasta dos (2) días después de la entrega.
En ese mismo plazo puede pedir el reembolso si algo salió mal; pasados los dos días no hay reembolso ni se puede pedir factura.

Cuando el comprador pide la factura, el vendedor recibe un aviso en su panel con el número de pedido y la fecha límite, y
tiene quince (15) días corridos para subir el XML de la factura emitida. HotClick le recuerda a los 5, 10 y 14 días.

Si el vendedor no puede emitir facturas electrónicas, HotClick la emite por su cuenta y el vendedor no tiene que hacer nada.

## Recargo por no subir la factura

Si vence el plazo sin que el vendedor suba el XML, el vendedor debe pagar un recargo equivalente al 13 % del total del pedido.
HotClick genera un enlace de pago por ese monto y se lo muestra en su panel (y por correo o mensaje, si están activos).

Si el enlace no se paga dentro de cinco (5) días desde que se generó, la tienda del vendedor deja de mostrarse al público y
no puede usar la caja ni registrar ventas nuevas. Conserva el acceso a su panel para pagar, subir la factura pendiente y
entregar los pedidos ya pagados. Al pagar el enlace, la tienda y la caja se reactivan automáticamente.

Si pasan diez (10) días de suspensión, HotClick se comunica con el vendedor para buscar una solución.

Si el pedido se reembolsa o se cancela antes de pagarse el recargo, la obligación se anula y el enlace deja de ser válido.
