package com.hotclick.service.hacienda;

import com.hotclick.model.ComprobanteFiscal;

import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BORRADOR, sin conectar: XML sin firmar de una nota de crédito (tipo 03) que anula por completo una factura o
 * tiquete aceptado. Repite las líneas y montos del XML original y agrega la referencia a ese documento.
 *
 * <p>Nada lo llama y no es un bean. Antes de usarlo falta: validar contra el XSD oficial de la nota de crédito,
 * criterio del contador (código de referencia y plazos), nota parcial, consecutivo, idempotencia y envío.
 */
public final class XmlNotaCreditoBorrador {

    private static final String RAIZ = "NotaCreditoElectronica";
    private static final String NS =
        "https://cdn.comprobanteselectronicos.go.cr/xml-schemas/v4.4/notaCreditoElectronica";
    /** Código de referencia de Hacienda: anula el documento referenciado. */
    private static final String CODIGO_ANULA = "01";

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss-06:00");
    private static final Pattern FIRMA =
        Pattern.compile("<(?:ds:)?Signature[\\s>].*?</(?:ds:)?Signature>\\s*", Pattern.DOTALL);
    private static final Pattern APERTURA = Pattern.compile("<(FacturaElectronica|TiqueteElectronico)\\b[^>]*>");

    private XmlNotaCreditoBorrador() {}

    /**
     * @param original    comprobante que se anula (01 o 04, ACEPTADO)
     * @param xmlOriginal XML de ese comprobante, firmado o sin firmar
     * @param nota        datos propios de la nota: clave, consecutivo y fecha de emisión
     * @param razon       motivo que verá Hacienda
     */
    public static String anulacionTotal(ComprobanteFiscal original, String xmlOriginal,
                                        ComprobanteFiscal nota, String razon) {
        exigirAnulable(original);
        if (razon == null || razon.isBlank()) {
            throw new IllegalArgumentException("La nota de crédito necesita un motivo");
        }
        String xml = FIRMA.matcher(xmlOriginal).replaceAll("");
        Matcher apertura = APERTURA.matcher(xml);
        if (!apertura.find()) {
            throw new IllegalStateException("El XML original no es una factura ni un tiquete");
        }
        String cierre = "</" + apertura.group(1) + ">";
        xml = apertura.replaceFirst("<" + RAIZ + " xmlns=\"" + NS + "\">");
        xml = reemplazar(xml, "Clave", nota.getClaveNumerica());
        xml = reemplazar(xml, "NumeroConsecutivo", nota.getNumeroConsecutivo());
        xml = reemplazar(xml, "FechaEmision", nota.getFechaEmision().format(FECHA));
        return xml.replace(cierre, referencia(original, razon) + "</" + RAIZ + ">");
    }

    private static void exigirAnulable(ComprobanteFiscal original) {
        boolean tipoValido = ComprobanteFiscal.TIPO_FACTURA.equals(original.getTipo())
            || ComprobanteFiscal.TIPO_TIQUETE.equals(original.getTipo());
        if (!tipoValido || !ComprobanteFiscal.ESTADO_ACEPTADO.equals(original.getEstado())) {
            throw new IllegalStateException("Solo se anula una factura o un tiquete aceptado");
        }
    }

    private static String reemplazar(String xml, String etiqueta, String valor) {
        Matcher m = Pattern.compile("<" + etiqueta + ">[^<]*</" + etiqueta + ">").matcher(xml);
        if (!m.find()) {
            throw new IllegalStateException("El XML original no tiene " + etiqueta);
        }
        return m.replaceFirst(Matcher.quoteReplacement("<" + etiqueta + ">" + escapar(valor) + "</" + etiqueta + ">"));
    }

    private static String referencia(ComprobanteFiscal original, String razon) {
        return "  <InformacionReferencia>\n"
            + "    <TipoDocIR>" + original.getTipo() + "</TipoDocIR>\n"
            + "    <Numero>" + escapar(original.getClaveNumerica()) + "</Numero>\n"
            + "    <FechaEmisionIR>" + original.getFechaEmision().format(FECHA) + "</FechaEmisionIR>\n"
            + "    <Codigo>" + CODIGO_ANULA + "</Codigo>\n"
            + "    <Razon>" + escapar(razon) + "</Razon>\n"
            + "  </InformacionReferencia>\n";
    }

    private static String escapar(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
