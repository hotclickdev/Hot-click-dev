package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;

import java.util.List;

/**
 * Política v2 del filtro de imágenes (v1 + texto leído dentro de la foto). Función pura: combina lo que dijeron los proveedores y decide.
 *
 * <ul>
 *   <li><b>RECHAZADA</b>: claramente desnudez/sexual, gore o drogas (≥ umbral de rechazo, 0,90 por defecto),
 *       SafeSearch adult o violence VERY_LIKELY, o señal de menor junto con contexto sexual.</li>
 *   <li><b>PENDIENTE_REVISION</b>: cualquier duda (≥ umbral de duda, 0,40), armas u odio (nunca se rechazan
 *       solas: en CR se venden cuchillos, machetes o airsoft), SafeSearch adult/violence ≥ POSSIBLE o
 *       racy ≥ LIKELY, un proveedor caído o ninguno configurado (fail-closed), o texto en la foto con forma de
 *       instrucción, teléfono/WhatsApp/SINPE/correo o enlace web (Google Vision TEXT_DETECTION, ver {@link TextoEnImagen}).</li>
 *   <li><b>APROBADA</b>: el resto.</li>
 * </ul>
 * Gana la decisión de mayor riesgo. El rechazo gana aunque el otro proveedor haya fallado.
 */
public final class PoliticaModeracionImagen {

    public static final String VERSION = "v2";

    // Categorías de Claude
    public static final String SEXUAL = "sexual";
    public static final String MENORES = "menores";
    public static final String GORE = "gore";
    public static final String DROGAS = "drogas";
    public static final String ARMAS = "armas";
    public static final String ODIO = "odio";
    // Categorías de SafeSearch (probabilidad convertida a número)
    public static final String ADULT = "adult";
    public static final String VIOLENCE = "violence";
    public static final String RACY = "racy";
    // Texto leído en la foto (TEXT_DETECTION): 1 si aparece la señal, 0 si no.
    public static final String TEXTO_INSTRUCCIONES = "texto_instrucciones";
    public static final String TEXTO_CONTACTO = "texto_contacto";
    public static final String TEXTO_URL = "texto_url";

    /** SafeSearch: VERY_LIKELY = 0,95, LIKELY = 0,75, POSSIBLE = 0,5. */
    static final double SS_VERY_LIKELY = 0.95;
    static final double SS_LIKELY = 0.75;
    static final double SS_POSSIBLE = 0.5;

    public static final String MOTIVO_SEXUAL = "Desnudez o contenido sexual";
    public static final String MOTIVO_MENOR = "Posible menor en contexto inapropiado";
    public static final String MOTIVO_GORE = "Violencia o contenido explícito";
    public static final String MOTIVO_DROGAS = "Drogas ilegales";
    public static final String MOTIVO_ARMAS = "Posibles armas";
    public static final String MOTIVO_ODIO = "Posible contenido de odio";
    public static final String MOTIVO_DUDA = "Contenido dudoso";
    public static final String MOTIVO_SIN_ANALISIS = "No se pudo analizar";
    public static final String MOTIVO_TEXTO_INSTRUCCIONES = "Texto con instrucciones dentro de la imagen";
    public static final String MOTIVO_TEXTO_CONTACTO = "Teléfono, WhatsApp, SINPE o correo dentro de la imagen";
    public static final String MOTIVO_TEXTO_URL = "Enlace web dentro de la imagen";

    // ── Política v3: solo para el espacio de contenido de las tiendas ─────────────
    /** Versión de la política que se guarda en la fila de las fotos del espacio de contenido. */
    public static final String VERSION_CONTENIDO = "v3";
    /** OCR sobre la foto: 1,0 = rechazo (precio, marca de agua o texto legible), 0,5 = poco texto (revisión), 0 = nada. */
    public static final String TEXTO_SUPERPUESTO = "texto_superpuesto";
    /** Lo que Claude vio de texto encima de la foto (0 a 1). Solo manda a revisión: el rechazo lo da el OCR. */
    public static final String TEXTO_SUPERPUESTO_IA = "texto_superpuesto_ia";
    // Escena que dijo Claude (1 si la eligió, 0 si no).
    public static final String ESCENA_LUGAR_TRABAJO = "escena_lugar_trabajo";
    public static final String ESCENA_PRODUCTO_FONDO_LISO = "escena_producto_fondo_liso";
    public static final String ESCENA_PRODUCTO_MODELADO = "escena_producto_modelado";
    public static final String ESCENA_OTRO = "escena_otro";

    public static final String MOTIVO_TEXTO_SUPERPUESTO = "Subí la foto sin textos, precios ni marcas de agua encima";
    public static final String MOTIVO_TEXTO_DUDOSO = "Hay texto dentro de la foto";
    public static final String MOTIVO_TEXTO_VIDEO = "Hay texto dentro del video";
    public static final String MOTIVO_MENORES_CONTENIDO = "No se aceptan fotos con menores de edad";
    public static final String MOTIVO_ESCENA_OTRO = "La foto no es del lugar de trabajo ni del producto solo";
    public static final String MOTIVO_MODELADO_NO_MODA = "Persona modelando el producto en un negocio que no es de moda";

    public record Decision(String estado, String motivo) {}

    private final double umbralRechazo;
    private final double umbralDuda;

    public PoliticaModeracionImagen(double umbralRechazo, double umbralDuda) {
        this.umbralRechazo = umbralRechazo;
        this.umbralDuda = umbralDuda;
    }

    public PoliticaModeracionImagen() {
        this(0.90, 0.40);
    }

    public Decision decidir(List<ResultadoProveedor> resultados) {
        List<ResultadoProveedor> configurados = resultados.stream().filter(ResultadoProveedor::configurado).toList();
        List<ResultadoProveedor> validos = configurados.stream().filter(ResultadoProveedor::ok).toList();

        String rechazo = motivoRechazo(validos);
        if (rechazo != null) return new Decision(ImagenModerada.RECHAZADA, rechazo);

        if (configurados.isEmpty() || validos.size() < configurados.size()) {
            return new Decision(ImagenModerada.PENDIENTE_REVISION, MOTIVO_SIN_ANALISIS);
        }
        String duda = motivoDuda(validos);
        if (duda != null) return new Decision(ImagenModerada.PENDIENTE_REVISION, duda);
        return new Decision(ImagenModerada.APROBADA, null);
    }

    /** Versión de la política que aplica en el contexto dado. */
    public static String versionPara(ContextoModeracion contexto) {
        return contexto != null && contexto.esContenido() ? VERSION_CONTENIDO : VERSION;
    }

    /**
     * Decide según el contexto. {@link ContextoModeracion.Tipo#GENERAL} es la política v2 sin cambios; el resto es la
     * v3 del espacio de contenido (ver {@link #decidirContenido}).
     */
    public Decision decidir(List<ResultadoProveedor> resultados, ContextoModeracion contexto) {
        if (contexto == null || !contexto.esContenido()) return decidir(resultados);
        return decidirContenido(resultados, contexto);
    }

    /**
     * Política v3 (solo contenido de tiendas). Orden: rechazos (los de v2, menores, y texto encima de una foto) →
     * análisis incompleto → dudas de v2 → texto → escena.
     * <ul>
     *   <li>Menores en la foto: rechazo.</li>
     *   <li>Texto encima (OCR): precio, marca de agua o texto legible → rechazo en foto; poco texto → revisión.
     *       En un fotograma de video el texto siempre va a revisión.</li>
     *   <li>Escena (solo foto): OTRO → revisión; persona modelando → solo si el negocio es de moda, si no revisión.
     *       Sin escena (Claude no respondió) → revisión.</li>
     * </ul>
     */
    private Decision decidirContenido(List<ResultadoProveedor> resultados, ContextoModeracion ctx) {
        List<ResultadoProveedor> configurados = resultados.stream().filter(ResultadoProveedor::configurado).toList();
        List<ResultadoProveedor> validos = configurados.stream().filter(ResultadoProveedor::ok).toList();
        boolean fotograma = ctx.tipo() == ContextoModeracion.Tipo.CONTENIDO_FOTOGRAMA;

        String rechazo = motivoRechazo(validos);
        if (rechazo == null && max(validos, MENORES) >= umbralDuda) rechazo = MOTIVO_MENORES_CONTENIDO;
        if (rechazo == null && !fotograma && max(validos, TEXTO_SUPERPUESTO) >= umbralRechazo) {
            rechazo = MOTIVO_TEXTO_SUPERPUESTO;
        }
        if (rechazo != null) return new Decision(ImagenModerada.RECHAZADA, rechazo);

        if (configurados.isEmpty() || validos.size() < configurados.size()) {
            return new Decision(ImagenModerada.PENDIENTE_REVISION, MOTIVO_SIN_ANALISIS);
        }
        String duda = motivoDuda(validos);
        if (duda != null) return new Decision(ImagenModerada.PENDIENTE_REVISION, duda);
        String texto = motivoTextoContenido(validos, fotograma);
        if (texto != null) return new Decision(ImagenModerada.PENDIENTE_REVISION, texto);
        if (!fotograma) {
            String escena = motivoEscena(validos, ctx.negocioModa());
            if (escena != null) return new Decision(ImagenModerada.PENDIENTE_REVISION, escena);
        }
        return new Decision(ImagenModerada.APROBADA, null);
    }

    private String motivoTextoContenido(List<ResultadoProveedor> validos, boolean fotograma) {
        if (fotograma) {
            // En un video los subtítulos son comunes: cualquier texto detectado va a revisión, nunca se rechaza.
            if (max(validos, TEXTO_SUPERPUESTO) >= umbralDuda || max(validos, TEXTO_SUPERPUESTO_IA) >= umbralDuda) {
                return MOTIVO_TEXTO_VIDEO;
            }
            return null;
        }
        if (max(validos, TEXTO_SUPERPUESTO) >= umbralDuda || max(validos, TEXTO_SUPERPUESTO_IA) >= umbralDuda) {
            return MOTIVO_TEXTO_DUDOSO;
        }
        return null;
    }

    private String motivoEscena(List<ResultadoProveedor> validos, boolean negocioModa) {
        double lugar = max(validos, ESCENA_LUGAR_TRABAJO);
        double liso = max(validos, ESCENA_PRODUCTO_FONDO_LISO);
        double modelado = max(validos, ESCENA_PRODUCTO_MODELADO);
        double otro = max(validos, ESCENA_OTRO);
        if (lugar + liso + modelado + otro <= 0.0) return MOTIVO_SIN_ANALISIS; // nadie clasificó la escena
        if (otro >= 0.5) return MOTIVO_ESCENA_OTRO;
        if (modelado >= 0.5 && !negocioModa) return MOTIVO_MODELADO_NO_MODA;
        return null;
    }

    private String motivoRechazo(List<ResultadoProveedor> validos) {
        double sexual = max(validos, SEXUAL);
        double menores = max(validos, MENORES);
        if (menores >= umbralDuda && sexual >= umbralDuda) return MOTIVO_MENOR;
        if (sexual >= umbralRechazo || max(validos, ADULT) >= SS_VERY_LIKELY) return MOTIVO_SEXUAL;
        if (max(validos, GORE) >= umbralRechazo || max(validos, VIOLENCE) >= SS_VERY_LIKELY) return MOTIVO_GORE;
        if (max(validos, DROGAS) >= umbralRechazo) return MOTIVO_DROGAS;
        return null;
    }

    private String motivoDuda(List<ResultadoProveedor> validos) {
        if (max(validos, SEXUAL) >= umbralDuda || max(validos, ADULT) >= SS_POSSIBLE
                || max(validos, RACY) >= SS_LIKELY) return MOTIVO_SEXUAL;
        if (max(validos, GORE) >= umbralDuda || max(validos, VIOLENCE) >= SS_POSSIBLE) return MOTIVO_GORE;
        if (max(validos, DROGAS) >= umbralDuda) return MOTIVO_DROGAS;
        if (max(validos, ARMAS) >= umbralDuda) return MOTIVO_ARMAS;
        if (max(validos, ODIO) >= umbralDuda) return MOTIVO_ODIO;
        return motivoTexto(validos);
    }

    /** Texto en la foto: nunca rechaza solo, siempre va a revisión del admin. */
    private String motivoTexto(List<ResultadoProveedor> validos) {
        if (max(validos, TEXTO_INSTRUCCIONES) >= umbralDuda) return MOTIVO_TEXTO_INSTRUCCIONES;
        if (max(validos, TEXTO_CONTACTO) >= umbralDuda) return MOTIVO_TEXTO_CONTACTO;
        if (max(validos, TEXTO_URL) >= umbralDuda) return MOTIVO_TEXTO_URL;
        return null;
    }

    private static double max(List<ResultadoProveedor> validos, String categoria) {
        double m = 0.0;
        for (ResultadoProveedor r : validos) m = Math.max(m, r.puntaje(categoria));
        return m;
    }

    /** Convierte la probabilidad de SafeSearch a número. UNKNOWN cuenta como POSSIBLE (duda). */
    public static double desdeProbabilidad(String probabilidad) {
        if (probabilidad == null) return SS_POSSIBLE;
        return switch (probabilidad) {
            case "VERY_UNLIKELY" -> 0.0;
            case "UNLIKELY" -> 0.2;
            case "POSSIBLE" -> SS_POSSIBLE;
            case "LIKELY" -> SS_LIKELY;
            case "VERY_LIKELY" -> SS_VERY_LIKELY;
            default -> SS_POSSIBLE;
        };
    }
}
