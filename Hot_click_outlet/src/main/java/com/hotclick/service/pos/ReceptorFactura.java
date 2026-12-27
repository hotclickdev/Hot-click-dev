package com.hotclick.service.pos;

import com.hotclick.dto.ReceptorFacturaDTO;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Receptor de la factura electrónica de una venta de caja, ya validado y normalizado.
 * {@code tipo} es el código de Hacienda (01 física, 02 jurídica, 03 DIMEX, 04 NITE, 05 extranjero).
 * Los mensajes de error son fijos: nunca repiten la identificación ni el correo recibidos.
 */
public record ReceptorFactura(String tipo, String identificacion, String nombre, String correo) {

    public static final String MSG_TIPO = "El tipo de identificación del receptor no es válido";
    public static final String MSG_IDENTIFICACION = "La identificación del receptor no tiene el formato de su tipo";
    public static final String MSG_NOMBRE = "El nombre o razón social del receptor es obligatorio (hasta 100 caracteres)";
    public static final String MSG_CORREO = "El correo del receptor no es válido";

    static final int MAX_NOMBRE = 100;
    static final int MAX_CORREO = 160;
    private static final Pattern CORREO = Pattern.compile("^[^\\s@<>\"]+@[^\\s@<>\"]+\\.[^\\s@<>\"]{2,}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    /** Código de Hacienda a partir del nombre que manda la caja o del código mismo; null si no existe. */
    public static String codigoDeTipo(String tipo) {
        if (tipo == null) return null;
        return switch (tipo.trim().toLowerCase(Locale.ROOT)) {
            case "fisica", "física", "01" -> "01";
            case "juridica", "jurídica", "02" -> "02";
            case "dimex", "03" -> "03";
            case "nite", "04" -> "04";
            case "extranjero", "05" -> "05";
            default -> null;
        };
    }

    /** Valida los cuatro datos y los devuelve normalizados. Lanza IllegalArgumentException con mensaje fijo. */
    public static ReceptorFactura validar(String tipoIdentificacion, String identificacion, String nombre, String correo) {
        String tipo = codigoDeTipo(tipoIdentificacion);
        if (tipo == null) throw new IllegalArgumentException(MSG_TIPO);

        String id = normalizarIdentificacion(tipo, identificacion);
        if (!identificacionValida(tipo, id)) throw new IllegalArgumentException(MSG_IDENTIFICACION);

        String nom = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (nom.isEmpty() || nom.length() > MAX_NOMBRE || CONTROL.matcher(nom).find() || tieneCaracterInvalidoXml(nom)) {
            throw new IllegalArgumentException(MSG_NOMBRE);
        }

        String cor = correo == null ? "" : correo.trim();
        if (cor.isEmpty() || cor.length() > MAX_CORREO || !CORREO.matcher(cor).matches()) {
            throw new IllegalArgumentException(MSG_CORREO);
        }
        return new ReceptorFactura(tipo, id, nom, cor);
    }

    public static ReceptorFactura validar(ReceptorFacturaDTO dto) {
        if (dto == null) return null;
        return validar(dto.getTipoIdentificacion(), dto.getIdentificacion(), dto.getNombre(), dto.getCorreo());
    }

    /** Cuerpo del cobro QR (Map libre): null si no viene; si viene, se valida igual que la venta directa. */
    public static ReceptorFactura desdeCuerpo(Object crudo) {
        if (crudo == null) return null;
        if (!(crudo instanceof Map<?, ?> m)) throw new IllegalArgumentException(MSG_TIPO);
        return validar(texto(m.get("tipoIdentificacion")), texto(m.get("identificacion")),
            texto(m.get("nombre")), texto(m.get("correo")));
    }

    private static String texto(Object o) {
        return o instanceof String s ? s : null;
    }

    /** Caracteres que XML 1.0 no admite: sustitutos sueltos, U+FFFE/U+FFFF y controles (rompen la firma del comprobante). */
    static boolean tieneCaracterInvalidoXml(String texto) {
        return texto.codePoints().anyMatch(cp ->
            !(cp == 0x9 || cp == 0xA || cp == 0xD
                || (cp >= 0x20 && cp <= 0x7E) || (cp >= 0xA0 && cp <= 0xD7FF) || (cp >= 0xE000 && cp <= 0xFFFD)
                || (cp >= 0x10000 && cp <= 0x10FFFF)));
    }

    static String normalizarIdentificacion(String tipo, String valor) {
        if (valor == null) return "";
        if ("05".equals(tipo)) return valor.replaceAll("[^0-9A-Za-z]", "").toUpperCase(Locale.ROOT);
        return valor.replaceAll("[\\s-]", "");
    }

    static boolean identificacionValida(String tipo, String id) {
        return switch (tipo) {
            case "01" -> id.matches("[1-9]\\d{8}");
            case "02", "04" -> id.matches("\\d{10}");
            case "03" -> id.matches("[1-9]\\d{10,11}");
            default -> id.matches("[0-9A-Z]{4,20}");
        };
    }
}
