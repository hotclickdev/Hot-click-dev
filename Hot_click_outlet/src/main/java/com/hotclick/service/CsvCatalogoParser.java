package com.hotclick.service;

import com.hotclick.dto.ProductoExtraidoDto;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * ESC-9: CSV con columnas conocidas (la plantilla) se lee sin IA. Así no depende del proveedor de IA
 * (antes cualquier falla de la IA era 500) y los errores dicen qué fila o columna falla (400).
 * Si las columnas no son las conocidas, devuelve vacío y el llamador sigue con la extracción por IA.
 */
public final class CsvCatalogoParser {

    static final int MAX_FILAS = 2000;

    private static final Map<String, String> ALIAS = Map.ofEntries(
        Map.entry("nombreproducto", "nombre"), Map.entry("nombre", "nombre"), Map.entry("producto", "nombre"),
        Map.entry("precioventa", "precioVenta"), Map.entry("precio", "precioVenta"),
        Map.entry("preciocompra", "precioCompra"), Map.entry("costo", "precioCompra"),
        Map.entry("stockactual", "stock"), Map.entry("stock", "stock"), Map.entry("cantidad", "stock"),
        Map.entry("sku", "sku"), Map.entry("codigo", "sku"),
        Map.entry("descripcioncorta", "descripcion"), Map.entry("descripcion", "descripcion"),
        Map.entry("imagenprincipalurl", "imagen"), Map.entry("imagen", "imagen"),
        Map.entry("marca", "marca"));

    private CsvCatalogoParser() {}

    /** Cifras con separadores: grupos de tres son miles, uno o dos dígitos al final son decimales. */
    private static final Pattern NUMERO = Pattern.compile("^(\\d{1,3}(?:[.,]\\d{3})*(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)$");

    public static Optional<List<ProductoExtraidoDto>> parsear(String contenido) {
        if (contenido == null) return Optional.empty();
        String texto = contenido.startsWith("\uFEFF") ? contenido.substring(1) : contenido;
        texto = texto.replace("\r\n", "\n").replace('\r', '\n');
        if (texto.isEmpty()) return Optional.empty();
        Tabla tabla = separarFilas(texto, separador(texto));
        List<List<String>> filas = tabla.filas();
        if (filas.isEmpty()) return Optional.empty(); // p. ej. un archivo que solo trae ""
        List<String> cabecera = filas.get(0);
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < cabecera.size(); i++) {
            String clave = ALIAS.get(normalizar(cabecera.get(i)));
            if (clave != null) col.putIfAbsent(clave, i);
        }
        if (!col.containsKey("nombre") || !col.containsKey("precioVenta")) return Optional.empty();
        if (tabla.filaSinCerrar() > 0) {
            throw new IllegalArgumentException("Fila " + tabla.filaSinCerrar() + ": hay una comilla (\") sin cerrar.");
        }

        List<ProductoExtraidoDto> out = new ArrayList<>();
        for (int n = 1; n < filas.size(); n++) {
            List<String> f = filas.get(n);
            if (f.size() == 1 && f.get(0).isBlank()) continue;
            if (out.size() >= MAX_FILAS) throw new IllegalArgumentException("El CSV tiene más de " + MAX_FILAS + " productos. Dividilo en varios archivos.");
            int fila = tabla.lineas().get(n);
            ProductoExtraidoDto p = new ProductoExtraidoDto();
            String nombre = valor(f, col, "nombre");
            if (nombre == null) throw new IllegalArgumentException("Fila " + fila + ": falta el nombre del producto.");
            p.setNombreProducto(nombre);
            p.setPrecioVenta(entero(f, col, "precioVenta", fila, true));
            p.setPrecioCompra(entero(f, col, "precioCompra", fila, false));
            p.setStockActual(entero(f, col, "stock", fila, false));
            p.setSku(valor(f, col, "sku"));
            p.setDescripcionCorta(valor(f, col, "descripcion"));
            p.setImagenPrincipalUrl(valor(f, col, "imagen"));
            p.setMarcaTexto(valor(f, col, "marca"));
            out.add(p);
        }
        if (out.isEmpty()) throw new IllegalArgumentException("El CSV no tiene productos debajo de la fila de títulos.");
        return Optional.of(out);
    }

    private static String normalizar(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").replaceAll("[^A-Za-z]", "").toLowerCase(Locale.ROOT);
    }

    private static String valor(List<String> f, Map<String, Integer> col, String clave) {
        Integer i = col.get(clave);
        if (i == null || i >= f.size()) return null;
        String v = f.get(i).trim();
        return v.isEmpty() ? null : v;
    }

    private static Integer entero(List<String> f, Map<String, Integer> col, String clave, int fila, boolean requerido) {
        String v = valor(f, col, clave);
        if (v == null) {
            if (requerido) throw new IllegalArgumentException("Fila " + fila + ": falta " + clave + ".");
            return null;
        }
        String limpio = v.replaceAll("(?i)CRC", "").replace("₡", "").replace("¢", "")
            .replaceAll("[\\s\\u00A0\\u202F]", "");
        if (!NUMERO.matcher(limpio).matches()) {
            throw new IllegalArgumentException("Fila " + fila + ": «" + v + "» no es un número válido en " + clave + ".");
        }
        try {
            int sepIdx = Math.max(limpio.lastIndexOf('.'), limpio.lastIndexOf(','));
            int decimales = sepIdx < 0 ? 0 : limpio.length() - sepIdx - 1;
            if (decimales > 2) decimales = 0;
            long d = Long.parseLong(limpio.replaceAll("[.,]", ""));
            long escala = 1;
            for (int i = 0; i < decimales; i++) escala *= 10;
            long redondeado = (d + escala / 2) / escala;
            if (redondeado < 0 || redondeado > Integer.MAX_VALUE) throw new NumberFormatException();
            return (int) redondeado;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Fila " + fila + ": «" + v + "» no es un número válido en " + clave + ".");
        }
    }

    /** El separador es «;» solo si la primera fila tiene más «;» que «,» fuera de comillas. */
    static char separador(String texto) {
        int py = 0;
        int co = 0;
        boolean comillas = false;
        boolean inicioDeCampo = true;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (comillas) {
                comillas = c != '"';
                continue;
            }
            if (c == '\n') break;
            if (c == '"' && inicioDeCampo) comillas = true;
            else if (c == ';') py++;
            else if (c == ',') co++;
            inicioDeCampo = c == ';' || c == ',' || (inicioDeCampo && Character.isWhitespace(c));
        }
        return py > co ? ';' : ',';
    }

    /** Filas ya separadas en campos, la línea donde empieza cada una y la de una comilla sin cerrar (0 si no hay). */
    private record Tabla(List<List<String>> filas, List<Integer> lineas, int filaSinCerrar) {}

    /**
     * Comillas dobles solo al inicio de un campo ("" escapa una comilla). En medio del texto son
     * literales: las pulgadas de «Pantalla 24"» no pueden juntar esa fila con la siguiente.
     */
    private static Tabla separarFilas(String texto, char sep) {
        List<List<String>> filas = new ArrayList<>();
        List<Integer> lineas = new ArrayList<>();
        List<String> fila = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean comillas = false;
        // Se lleva aparte para no recorrer el campo en cada comilla (costo cuadrático).
        boolean enBlanco = true;
        int linea = 1;
        int inicio = 1;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c == '\n') linea++;
            if (comillas) {
                if (c == '"' && i + 1 < texto.length() && texto.charAt(i + 1) == '"') { cur.append('"'); i++; enBlanco = false; }
                else if (c == '"') comillas = false;
                else { cur.append(c); enBlanco &= Character.isWhitespace(c); }
            } else if (c == '"' && enBlanco) {
                cur.setLength(0);
                comillas = true;
            } else if (c == sep) {
                fila.add(cur.toString());
                cur.setLength(0);
                enBlanco = true;
            } else if (c == '\n') {
                fila.add(cur.toString());
                cur.setLength(0);
                enBlanco = true;
                filas.add(fila);
                lineas.add(inicio);
                fila = new ArrayList<>();
                inicio = linea;
            } else {
                cur.append(c);
                enBlanco &= Character.isWhitespace(c);
            }
        }
        if (comillas || cur.length() > 0 || !fila.isEmpty()) {
            fila.add(cur.toString());
            filas.add(fila);
            lineas.add(inicio);
        }
        return new Tabla(filas, lineas, comillas ? inicio : 0);
    }
}
