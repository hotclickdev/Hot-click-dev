package com.hotclick.exception;

/**
 * El checkout no pudo avanzar por contención. Qué queda hecho depende del momento:
 * <ul>
 *   <li>{@link Causa#PROVEEDOR_OCUPADO}: ya hay el máximo de compras simultáneas hablando con la pasarela y no se
 *       liberó un cupo en la espera corta. Se responde 503 con {@code Retry-After}. Ocurre ANTES de abrir la
 *       transacción y de hablar con ONVO: no se creó nada y reintentar es seguro.</li>
 *   <li>{@link Causa#PRODUCTO_EN_USO}: otra compra retiene el producto más del tope de espera de locks (o hubo un
 *       deadlock). Se responde 409. Lo normal es que ocurra al reservar el stock o resolver al invitado, también
 *       ANTES de llamar a ONVO: la transacción se revierte, no queda pedido, pago ni stock reservado y reintentar es
 *       seguro. Si el fallo llegara DESPUÉS de que ONVO creó la sesión o el intent (error al guardar, corte en el
 *       commit), la transacción también se revierte, pero en ONVO puede quedar una sesión o un intent sin fila de
 *       Pago en nuestra base. Eso ya pasaba antes de este cambio (entonces el comprador veía un 500): no lo causa ni
 *       lo cubre esta excepción; lo detectaría una alerta de intents sin Pago, que es trabajo aparte.</li>
 * </ul>
 * Texto fijo, sin datos del comprador ni del pedido. Sin traza de pila: bajo una avalancha se lanzan muchas.
 */
public class CheckoutOcupadoException extends RuntimeException {

    public enum Causa { PROVEEDOR_OCUPADO, PRODUCTO_EN_USO }

    public static final String CODIGO_PROVEEDOR = "CHECKOUT_OCUPADO";
    public static final String CODIGO_PRODUCTO = "CHECKOUT_PRODUCTO_EN_USO";
    public static final String MENSAJE_PROVEEDOR =
        "Estamos recibiendo muchas compras al mismo tiempo. Esperá unos segundos y probá de nuevo.";
    public static final String MENSAJE_PRODUCTO =
        "Hay otra compra en curso con alguno de estos productos. Esperá unos segundos y probá de nuevo.";
    public static final int RETRY_AFTER_SEGUNDOS = 5;

    private final Causa causa;

    public CheckoutOcupadoException(Causa causa, Throwable origen) {
        super(causa == Causa.PROVEEDOR_OCUPADO ? MENSAJE_PROVEEDOR : MENSAJE_PRODUCTO, origen, false, false);
        this.causa = causa;
    }

    public Causa getCausa() { return causa; }

    public String getCodigo() {
        return causa == Causa.PROVEEDOR_OCUPADO ? CODIGO_PROVEEDOR : CODIGO_PRODUCTO;
    }
}
