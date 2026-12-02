package com.hotclick.service.fondo;

import java.util.Locale;
import java.util.Set;

/**
 * Modelos de quitar fondo que HotClick puede usar en producción por su licencia.
 *
 * <ul>
 *   <li>{@code u2net}: Apache-2.0, uso comercial permitido. Es el modelo activo.</li>
 *   <li>{@code isnet-general-use}: se entrenó con DIS5K (términos no comerciales). Queda en la lista solo para
 *       poder cambiar por configuración el día que los autores de DIS den permiso escrito. No activarlo antes.</li>
 * </ul>
 * Fuera de la lista, siempre: {@code bria-rmbg} (el modelo por defecto de rembg, no comercial), {@code silueta}
 * (sin licencia), {@code u2netp} (calidad mala) y los {@code birefnet-*} (DIS5K, no caben en memoria).
 */
public final class ModelosFondoPermitidos {

    public static final String U2NET = "u2net";
    public static final String ISNET = "isnet-general-use";

    public static final Set<String> PERMITIDOS = Set.of(U2NET, ISNET);

    private ModelosFondoPermitidos() {
    }

    /** Nombre normalizado si está permitido; {@code null} si no (incluido vacío o el default de rembg). */
    public static String normalizar(String modelo) {
        if (modelo == null) return null;
        String m = modelo.trim().toLowerCase(Locale.ROOT);
        return PERMITIDOS.contains(m) ? m : null;
    }

    public static boolean permitido(String modelo) {
        return normalizar(modelo) != null;
    }
}
