package com.hotclick.service.encargofoto;

import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.utils.InputSanitizer;
import org.jsoup.parser.Parser;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Valida y limpia lo que llega a {@code POST /api/public/encargos-foto}. El endpoint es público: todo tiene tope,
 * los textos quedan sin HTML y la foto solo puede ser una referencia ya subida por {@code /api/servicios/fotos}.
 */
public final class EncargoFotoEntrada {

    static final int DESCRIPCION_MIN = 5;
    static final int DESCRIPCION_MAX = 1000;
    static final int NOMBRE_MAX = 100;
    static final int CORREO_MAX = 150;
    static final int CANTIDAD_MAX = 1000;
    static final int PRESUPUESTO_MAX = 100_000_000;
    static final int MENSAJE_MAX = 1000;
    static final int NOTA_MAX = 2000;

    /** Sin repeticiones anidadas: lineal aun con entradas hostiles. */
    private static final Pattern CORREO = Pattern.compile("[^@\\s<>\"']{1,64}@[a-z0-9-]{1,63}(?:\\.[a-z0-9-]{1,63}){1,4}");
    private static final Pattern TELEFONO = Pattern.compile("\\+?\\d{7,15}");

    private static final InputSanitizer SANITIZER = new InputSanitizer();

    private EncargoFotoEntrada() {}

    /** Cuerpo del POST tal como lo manda el navegador. */
    public record Peticion(String descripcion, Integer cantidad, Integer presupuesto, String nombre, String correo,
                           String telefono, String foto, Boolean aceptaFoto, Boolean aceptaPrivacidad,
                           Boolean autorizaAvisar, List<String> negocios, String turnstileToken) {}

    /** Encargo ya validado. {@code negocios} viene vacío si la persona no autorizó avisar. */
    public record Datos(String descripcion, Integer cantidad, Integer presupuesto, String nombre, String correo,
                        String telefono, String foto, boolean autorizaAvisar, Set<String> negocios) {}

    public static Datos validar(Peticion p, boolean conCuenta) {
        exigir(p != null, "Faltan los datos del encargo");
        exigir(Boolean.TRUE.equals(p.aceptaPrivacidad()), "Tenés que aceptar el uso de tus datos para dejar el encargo");
        String descripcion = limpiar(p.descripcion());
        exigir(descripcion.length() >= DESCRIPCION_MIN, "Contanos qué producto buscás");
        exigir(descripcion.length() <= DESCRIPCION_MAX, "La descripción es demasiado larga");
        exigir(p.cantidad() == null || (p.cantidad() >= 1 && p.cantidad() <= CANTIDAD_MAX), "La cantidad no es válida");
        exigir(p.presupuesto() == null || (p.presupuesto() >= 1 && p.presupuesto() <= PRESUPUESTO_MAX),
            "El presupuesto no es válido");
        String nombre = limpiar(p.nombre());
        exigir(nombre.length() <= NOMBRE_MAX, "El nombre es demasiado largo");

        String correo = conCuenta ? null : correo(p.correo());
        String telefono = telefono(p.telefono());
        exigir(conCuenta || correo != null || telefono != null, "Dejanos un correo o un teléfono para responderte");

        boolean avisar = Boolean.TRUE.equals(p.autorizaAvisar());
        return new Datos(descripcion, p.cantidad(), p.presupuesto(), nombre.isEmpty() ? null : nombre, correo, telefono,
            foto(p), avisar, avisar ? negocios(p.negocios()) : Set.of());
    }

    private static String foto(Peticion p) {
        if (p.foto() == null || p.foto().isBlank()) return null;
        exigir(Boolean.TRUE.equals(p.aceptaFoto()), "Falta tu permiso para adjuntar la foto");
        exigir(SolicitudServicioFotos.esReferencia(p.foto().trim()), "La foto del encargo no es válida");
        return p.foto().trim();
    }

    private static Set<String> negocios(List<String> slugs) {
        Set<String> unicos = new LinkedHashSet<>(slugs == null ? List.of() : slugs);
        unicos.removeIf(s -> s == null || s.isBlank() || s.length() > 100);
        exigir(unicos.size() <= EncargoFotoConfig.MAX_NEGOCIOS, "Podés elegir hasta 3 negocios");
        return unicos;
    }

    private static String correo(String valor) {
        if (valor == null || valor.isBlank()) return null;
        String limpio = valor.trim().toLowerCase(java.util.Locale.ROOT);
        exigir(limpio.length() <= CORREO_MAX && CORREO.matcher(limpio).matches(), "El correo no es válido");
        return limpio;
    }

    private static String telefono(String valor) {
        if (valor == null || valor.isBlank()) return null;
        String limpio = valor.replaceAll("[\\s().-]", "");
        exigir(TELEFONO.matcher(limpio).matches(), "El teléfono no es válido");
        return limpio;
    }

    /** Texto plano: sin etiquetas, sin caracteres de control y con «&» como lo escribió la persona. */
    static String limpiar(String valor) {
        if (valor == null) return "";
        return Parser.unescapeEntities(SANITIZER.clean(valor), false).replaceAll("[<>]", "").trim();
    }

    static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new IllegalArgumentException(mensaje);
    }
}
