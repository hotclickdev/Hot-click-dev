package com.hotclick.service.extraccion;

import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
class ExtraccionPrecioRegexExtractor {

    // Regex para detectar precios en USD: $12.99 / USD 1,299.99 / 1.299 USD (grupos de miles + decimales opcionales)
    // Primero la forma con grupos de miles; si no hay ninguno, el número seguido ($1500 no puede quedar en 150).
    private static final String MONTO = "(?:\\d{1,3}(?:[.,]\\d{3})++|\\d{1,6})(?:[.,]\\d{1,2})?";
    private static final Pattern PRECIO_USD = Pattern.compile(
        "(?:USD|US\\$|\\$)\\s*(" + MONTO + ")(?!\\d)|" +
        "(?<![\\d.,])(" + MONTO + ")\\s*(?:USD|US\\$)"
    );

    String extraerTextoPrecio(String texto) {
        Matcher m = PRECIO_USD.matcher(texto);
        if (!m.find()) return null;
        return m.group(1) != null ? m.group(1) : m.group(2);
    }
}
