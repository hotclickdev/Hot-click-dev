package com.hotclick.dto.json;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.hotclick.dto.ProductoRequestDTO;

import java.io.IOException;
import java.math.BigDecimal;

/**
 * N-031: enteros del formulario de producto (precios y stock).
 * <ul>
 *   <li>Un valor con decimales no se trunca en silencio: queda marcado en el DTO y el alta o la edición lo
 *       rechazan. No se lanza aquí porque en el bulk una fila mala no debe tumbar el lote entero.</li>
 *   <li>Un entero fuera de rango se lleva al extremo del {@code Integer}, así responde la validación del tope
 *       con su mensaje y no el genérico «Formato de datos inválido».</li>
 * </ul>
 */
public class EnteroProductoDeserializer extends StdDeserializer<Integer> {

    private static final BigDecimal MAX = BigDecimal.valueOf(Integer.MAX_VALUE);
    private static final BigDecimal MIN = BigDecimal.valueOf(Integer.MIN_VALUE);

    public EnteroProductoDeserializer() {
        super(Integer.class);
    }

    @Override
    public Integer deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        JsonToken t = p.currentToken();
        if (t == JsonToken.VALUE_NUMBER_INT || t == JsonToken.VALUE_NUMBER_FLOAT) {
            return aEntero(p.getDecimalValue(), p, ctxt);
        }
        if (t == JsonToken.VALUE_STRING) {
            String s = p.getText().trim();
            if (s.isEmpty()) return null;
            // Un numero entero razonable no pasa de 20 caracteres; evita convertir textos enormes.
            if (s.length() > 20) {
                return (Integer) ctxt.handleWeirdStringValue(Integer.class, "(texto demasiado largo)", "debe ser un número entero");
            }
            BigDecimal valor;
            try {
                valor = new BigDecimal(s);
            } catch (NumberFormatException e) {
                return (Integer) ctxt.handleWeirdStringValue(Integer.class, s, "debe ser un número entero");
            }
            return aEntero(valor, p, ctxt);
        }
        return (Integer) ctxt.handleUnexpectedToken(Integer.class, p);
    }

    private static Integer aEntero(BigDecimal v, JsonParser p, DeserializationContext ctxt) throws IOException {
        // Se compara antes de convertir: 1e999999999 no llega a expandirse.
        if (v.compareTo(MAX) > 0) return Integer.MAX_VALUE;
        if (v.compareTo(MIN) < 0) return Integer.MIN_VALUE;
        if (v.stripTrailingZeros().scale() > 0) {
            if (!(p.currentValue() instanceof ProductoRequestDTO dto)) {
                return (Integer) ctxt.handleWeirdNumberValue(Integer.class, v, "debe ser un número entero");
            }
            dto.marcarValorConDecimales();
        }
        return v.intValue();
    }
}
