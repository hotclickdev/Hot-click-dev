package com.hotclick.service.pos;

import com.hotclick.exception.PosValidacionException;

import java.math.BigDecimal;

/**
 * Validación de las entradas numéricas de la caja (POS). Solo valida el formato y el rango de lo que escribe el
 * cajero: no cambia precios, comisiones ni ninguna regla de dinero.
 */
public final class PosEntradas {

    /** Fondo inicial máximo de una caja (₡10 millones, igual que la pantalla de apertura). */
    public static final int FONDO_MAXIMO = 10_000_000;
    /** Efectivo máximo que se puede declarar al cerrar un turno. */
    public static final int DECLARADO_MAXIMO = 1_000_000_000;
    /** Tope razonable del monto que entrega el cliente en una venta en efectivo. */
    public static final int RECIBIDO_MAXIMO = 100_000_000;
    public static final int NOTAS_MAXIMO = 500;

    private PosEntradas() { }

    /** Fondo inicial: ausente = 0; entero entre 0 y {@link #FONDO_MAXIMO}. */
    public static int montoInicial(Object crudo) {
        return entero(crudo, 0, FONDO_MAXIMO, PosValidacionException.MONTO_INICIAL,
            "El fondo inicial tiene que ser un monto entre ₡0 y ₡" + FONDO_MAXIMO);
    }

    /** Efectivo contado al cerrar: ausente = 0; entero entre 0 y {@link #DECLARADO_MAXIMO}. */
    public static int montoDeclarado(Object crudo) {
        return entero(crudo, 0, DECLARADO_MAXIMO, PosValidacionException.MONTO_DECLARADO,
            "El efectivo contado tiene que ser un monto entre ₡0 y ₡" + DECLARADO_MAXIMO);
    }

    /** Notas del cierre: texto de hasta {@link #NOTAS_MAXIMO} caracteres (o ausente). */
    public static String notas(Object crudo) {
        if (crudo == null) return null;
        if (!(crudo instanceof String s)) {
            throw new PosValidacionException(PosValidacionException.NOTAS, "Las notas tienen que ser texto");
        }
        if (s.length() > NOTAS_MAXIMO) {
            throw new PosValidacionException(PosValidacionException.NOTAS,
                "Las notas no pueden pasar de " + NOTAS_MAXIMO + " caracteres");
        }
        return s;
    }

    /** Descuento solicitado en una venta: null = 0; no negativo (el tope contra el subtotal lo aplica la venta). */
    public static int descuento(Integer solicitado) {
        if (solicitado == null) return 0;
        if (solicitado < 0) {
            throw new PosValidacionException(PosValidacionException.DESCUENTO,
                "El descuento no puede ser negativo");
        }
        return solicitado;
    }

    /** Descuento contra el subtotal de la venta: 0 a 100 % del subtotal, nunca más. */
    public static void descuentoContraSubtotal(int descuento, long subtotal) {
        if (descuento > subtotal) {
            throw new PosValidacionException(PosValidacionException.DESCUENTO,
                "El descuento (₡" + descuento + ") no puede ser mayor que el total de la venta (₡" + subtotal + ")",
                java.util.Map.of("descuento", descuento, "subtotal", subtotal));
        }
    }

    /**
     * Monto recibido en una venta en efectivo. Ausente (null) se acepta; si viene, no es negativo, no pasa del tope
     * y alcanza para el total.
     */
    public static void montoRecibidoEfectivo(Integer recibido, int total) {
        if (recibido == null) return;
        if (recibido < 0 || recibido > RECIBIDO_MAXIMO) {
            throw new PosValidacionException(PosValidacionException.MONTO_RECIBIDO,
                "El monto recibido tiene que estar entre ₡0 y ₡" + RECIBIDO_MAXIMO);
        }
        if (recibido < total) {
            throw new PosValidacionException(PosValidacionException.MONTO_RECIBIDO_INSUFICIENTE,
                "El monto recibido (₡" + recibido + ") no alcanza para el total (₡" + total + ")",
                java.util.Map.of("recibido", recibido, "total", total));
        }
    }

    private static final java.util.regex.Pattern NOMBRE_PROHIBIDO =
        java.util.regex.Pattern.compile("[<>\"`{}\\\\$;=|]|\\p{Cntrl}");
    private static final java.util.regex.Pattern TELEFONO =
        java.util.regex.Pattern.compile("^\\+?[0-9][0-9 ()\\-]{5,18}[0-9]$");
    private static final java.util.regex.Pattern CORREO =
        java.util.regex.Pattern.compile("^[^\\s@<>\"',;]+@[^\\s@<>\"',;]+\\.[^\\s@<>\"',;]{2,}$");
    public static final int NOMBRE_MAXIMO = 100;
    public static final int CORREO_MAXIMO = 254;

    /**
     * Alta rápida de un cliente desde la caja: nombre obligatorio (hasta 100, sin caracteres de marcado ni de
     * control), teléfono y correo opcionales con formato válido.
     */
    public static void clienteNuevo(String nombre, String telefono, String correo) {
        if (nombre == null || nombre.isBlank()) {
            throw new PosValidacionException(PosValidacionException.CLIENTE, "El nombre es requerido");
        }
        if (nombre.trim().length() > NOMBRE_MAXIMO || NOMBRE_PROHIBIDO.matcher(nombre).find()) {
            throw new PosValidacionException(PosValidacionException.CLIENTE,
                "El nombre del cliente es inválido: hasta " + NOMBRE_MAXIMO + " caracteres y sin símbolos especiales");
        }
        if (telefono != null && !telefono.isBlank() && !TELEFONO.matcher(telefono.trim()).matches()) {
            throw new PosValidacionException(PosValidacionException.CLIENTE_TELEFONO,
                "El teléfono es inválido: usá solo números, entre 7 y 20 caracteres");
        }
        if (correo != null && !correo.isBlank()
                && (correo.trim().length() > CORREO_MAXIMO || !CORREO.matcher(correo.trim()).matches())) {
            throw new PosValidacionException(PosValidacionException.CLIENTE_CORREO, "El correo del cliente es inválido");
        }
    }

    private static int entero(Object crudo, int min, int max, String codigo, String mensaje) {
        if (crudo == null) return 0;
        BigDecimal valor;
        try {
            if (crudo instanceof Number n) {
                valor = new BigDecimal(n.toString());
            } else if (crudo instanceof String s && !s.isBlank()) {
                valor = new BigDecimal(s.trim());
            } else {
                throw new PosValidacionException(codigo, mensaje);
            }
        } catch (NumberFormatException e) {
            throw new PosValidacionException(codigo, mensaje);
        }
        if (valor.stripTrailingZeros().scale() > 0 || valor.compareTo(BigDecimal.valueOf(min)) < 0
                || valor.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new PosValidacionException(codigo, mensaje);
        }
        return valor.intValueExact();
    }
}
