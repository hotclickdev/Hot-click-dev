package com.hotclick.exception;

import java.util.Map;

/**
 * Entrada inválida en la caja (POS): monto, descuento o cliente fuera de regla. Lleva un {@code codigo} estable
 * (POS_*) para que el front muestre el mensaje traducido (es/en/pt); el {@code message} queda en español como respaldo.
 * Es un IllegalArgumentException: los manejadores existentes la siguen respondiendo como 400.
 */
public class PosValidacionException extends IllegalArgumentException {

    public static final String MONTO_INICIAL = "POS_MONTO_INICIAL_INVALIDO";
    public static final String MONTO_DECLARADO = "POS_MONTO_DECLARADO_INVALIDO";
    public static final String MONTO_RECIBIDO = "POS_MONTO_RECIBIDO_INVALIDO";
    public static final String MONTO_RECIBIDO_INSUFICIENTE = "POS_MONTO_RECIBIDO_INSUFICIENTE";
    public static final String DESCUENTO = "POS_DESCUENTO_INVALIDO";
    public static final String CLIENTE = "POS_CLIENTE_INVALIDO";
    public static final String CLIENTE_TELEFONO = "POS_CLIENTE_TELEFONO_INVALIDO";
    public static final String CLIENTE_CORREO = "POS_CLIENTE_CORREO_INVALIDO";
    public static final String NOTAS = "POS_NOTAS_INVALIDAS";

    private final String codigo;
    private final transient Map<String, Object> datos;

    public PosValidacionException(String codigo, String mensaje) {
        this(codigo, mensaje, Map.of());
    }

    public PosValidacionException(String codigo, String mensaje, Map<String, Object> extra) {
        super(mensaje);
        this.codigo = codigo;
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>(extra);
        m.put("codigo", codigo);
        this.datos = java.util.Collections.unmodifiableMap(m);
    }

    public String getCodigo() { return codigo; }

    /** Cuerpo {@code data} de la respuesta de error: {@code {codigo, ...}}. */
    public Map<String, Object> datos() { return datos; }
}
