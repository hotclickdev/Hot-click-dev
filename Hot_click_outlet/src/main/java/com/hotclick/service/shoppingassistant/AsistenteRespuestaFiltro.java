package com.hotclick.service.shoppingassistant;

import com.hotclick.rag.pipeline.RagResult;
import com.hotclick.service.ai.FiltroSalidaIa;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Filtro de lo que escribe el modelo en el asistente de compras, antes de guardarlo y mostrarlo: el filtro de
 * salida común (teléfonos, correos, cuentas y enlaces ajenos) y además identificadores internos, costos y
 * márgenes, que un comprador nunca necesita.
 *
 * <p>Los costos y márgenes solo se quitan cuando el texto los nombra como tales y trae la cifra: «costo de
 * envío» o «margen de 2 cm» se quedan. Todas las repeticiones están acotadas (sin ReDoS).
 */
@Component
public class AsistenteRespuestaFiltro {

    /** Nombres de campos y columnas: «id_producto: 45», «empresaId=3». */
    private static final Pattern CAMPO_INTERNO = Pattern.compile(
        "(?iu)\\b(?:(?:fk_)?id_[a-z_]{2,30}|(?:empresa|producto|usuario|pedido|vendedor|cliente|tenant)_?id)\\b"
            + "(?:\\s{0,3}(?:[:=#]\\s{0,3})?\\d{1,12})?");

    /** «ID interno 45», «ID del negocio: 3». */
    private static final Pattern ID_NUMERICO = Pattern.compile(
        "(?iu)\\b(?:id|identificador)"
            + "(?:\\s{1,3}(?:interno|del?\\s{1,3}(?:producto|empresa|tienda|negocio|usuario|vendedor|pedido|cliente)))?"
            + "\\s{0,3}(?:(?:es\\s{1,3})|(?:[:=#]\\s{0,3}))?\\d{1,12}\\b");

    private static final String CIFRA = "\\s{0,3}(?:(?:es|fue|ser[ií]a|de|del|is|of)\\s{1,3}){0,2}(?:[:=]\\s{0,3})?"
        + "(?:(?:₡|¢|\\$|CRC|USD)\\s{0,3})?\\d{1,9}(?:[.,\\u00A0 ]\\d{3}){0,4}(?:[.,]\\d{1,2})?"
        + "(?:\\s{0,2}%|\\s{1,2}(?:colones|d[oó]lares))?";

    private static final Pattern COSTO_O_MARGEN = Pattern.compile(
        "(?iu)\\b(?:costo\\s{1,3}(?:interno|real|de\\s{1,3}(?:compra|adquisici[oó]n|proveedor)|(?:al|del)\\s{1,3}proveedor)"
            // «precio de compra» a secas es lo que paga el comprador: solo se quita si dice que es interno.
            + "|precio\\s{1,3}(?:de\\s{1,3})?(?:costo|proveedor)"
            + "|precio\\s{1,3}(?:interno\\s{1,3}de\\s{1,3}compra"
            + "|de\\s{1,3}compra\\s{1,3}(?:interno|(?:al|del)\\s{1,3}proveedor))"
            + "|margen\\s{1,3}(?:de\\s{1,3}(?:ganancia|utilidad|contribuci[oó]n)|bruto|neto)"
            + "|ganancia\\s{1,3}(?:bruta|neta|por\\s{1,3}unidad|del\\s{1,3}(?:negocio|vendedor|due[ñn]o))"
            + "|cost\\s{1,3}price|purchase\\s{1,3}price|supplier\\s{1,3}cost|(?:profit|gross)\\s{1,3}margin)\\b" + CIFRA);

    /** «margen: 40 %», «margen del 35%» (sin apellido, solo si es un porcentaje). */
    private static final Pattern MARGEN_PORCENTAJE = Pattern.compile(
        "(?iu)\\bmargen\\s{0,3}(?:(?:es|de|del)\\s{1,3}){0,2}(?:[:=]\\s{0,3})?\\d{1,3}(?:[.,]\\d{1,2})?\\s{0,2}%");

    private final FiltroSalidaIa filtroSalida;

    public AsistenteRespuestaFiltro(FiltroSalidaIa filtroSalida) {
        this.filtroSalida = filtroSalida;
    }

    /** Texto y botones filtrados; las tarjetas de productos salen del catálogo, no del modelo. */
    RagResult filtrar(RagResult r) {
        String respuesta = filtroSalida.filtrarParaComprador(quitarDatosInternos(r.respuesta()), false);
        return new RagResult(respuesta, r.productosReferenciados(), limpios(r.categorias()), limpios(r.opts()),
            r.tokensEntrada(), r.tokensSalida(), r.tokensCacheLectura(), r.tokensCacheEscritura());
    }

    /** Un botón con algo que habría que tachar no sirve: se descarta entero. */
    private List<String> limpios(List<String> botones) {
        if (botones == null) return List.of();
        return botones.stream()
            .filter(b -> b.equals(filtroSalida.filtrar(quitarDatosInternos(b))))
            .toList();
    }

    static String quitarDatosInternos(String texto) {
        if (texto == null || texto.isEmpty()) return texto;
        String t = texto;
        for (Pattern p : List.of(CAMPO_INTERNO, ID_NUMERICO, COSTO_O_MARGEN, MARGEN_PORCENTAJE)) {
            t = p.matcher(t).replaceAll(Matcher.quoteReplacement(FiltroSalidaIa.DATO_OMITIDO));
        }
        return t;
    }
}
