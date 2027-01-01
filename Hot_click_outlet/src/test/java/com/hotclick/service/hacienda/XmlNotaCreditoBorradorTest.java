package com.hotclick.service.hacienda;

import com.hotclick.model.ComprobanteFiscal;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Borrador de la nota de crédito total: no valida contra el XSD oficial (no está en el repo). */
class XmlNotaCreditoBorradorTest {

    private static final String XML_TIQUETE = """
        <?xml version="1.0" encoding="utf-8"?>
        <TiqueteElectronico xmlns="https://cdn.comprobanteselectronicos.go.cr/xml-schemas/v4.4/tiqueteElectronico">
          <Clave>clave-original</Clave>
          <NumeroConsecutivo>consecutivo-original</NumeroConsecutivo>
          <FechaEmision>2026-12-01T10:00:00-06:00</FechaEmision>
          <ResumenFactura>
            <TotalComprobante>1130</TotalComprobante>
          </ResumenFactura>
        <ds:Signature xmlns:ds="http://www.w3.org/2000/09/xmldsig#"><ds:SignatureValue>x</ds:SignatureValue></ds:Signature></TiqueteElectronico>
        """;

    private static ComprobanteFiscal comprobante(String clave, String consecutivo, LocalDateTime fecha) {
        ComprobanteFiscal cf = new ComprobanteFiscal();
        cf.setClaveNumerica(clave);
        cf.setNumeroConsecutivo(consecutivo);
        cf.setFechaEmision(fecha);
        return cf;
    }

    private static ComprobanteFiscal original(String estado) {
        ComprobanteFiscal cf = comprobante("clave-original", "consecutivo-original",
            LocalDateTime.of(2026, 12, 1, 10, 0));
        cf.setTipo(ComprobanteFiscal.TIPO_TIQUETE);
        cf.setEstado(estado);
        return cf;
    }

    private static ComprobanteFiscal nota() {
        return comprobante("clave-nota", "consecutivo-nota", LocalDateTime.of(2026, 12, 2, 9, 30));
    }

    @Test
    void anulacionTotal_conservaMontosYReferenciaElOriginal() {
        String xml = XmlNotaCreditoBorrador.anulacionTotal(
            original(ComprobanteFiscal.ESTADO_ACEPTADO), XML_TIQUETE, nota(), "Devolución <total>");

        assertThat(xml)
            .contains("<NotaCreditoElectronica xmlns=")
            .contains("</NotaCreditoElectronica>")
            .contains("<Clave>clave-nota</Clave>")
            .contains("<NumeroConsecutivo>consecutivo-nota</NumeroConsecutivo>")
            .contains("<FechaEmision>2026-12-02T09:30:00-06:00</FechaEmision>")
            .contains("<TotalComprobante>1130</TotalComprobante>")
            .contains("<TipoDocIR>04</TipoDocIR>")
            .contains("<Numero>clave-original</Numero>")
            .contains("<Razon>Devolución &lt;total&gt;</Razon>")
            .doesNotContain("Signature")
            .doesNotContain("TiqueteElectronico");
    }

    @Test
    void comprobanteSinAceptar_noSeAnula() {
        ComprobanteFiscal enviado = original(ComprobanteFiscal.ESTADO_ENVIADO);
        ComprobanteFiscal nota = nota();

        assertThatThrownBy(() -> XmlNotaCreditoBorrador.anulacionTotal(enviado, XML_TIQUETE, nota, "x"))
            .isInstanceOf(IllegalStateException.class);
    }
}
