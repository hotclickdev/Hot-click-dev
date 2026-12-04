package com.hotclick.service.publicchat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Ajuste del dueño (03-dic): WhatsApp de la tienda solo para atención y enlace directo de pago. Datos ficticios. */
@DisplayName("[NEGOCIO] Chat público: WhatsApp de atención y enlace directo de pago")
class PublicChatPagoDirectoTest {

    private final PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
    private static final PublicChatPromptBuilder.Contacto CONTACTO =
        new PublicChatPromptBuilder.Contacto("50600001111", "https://hotclick.lat/checkout");

    @Test
    @DisplayName("Enlace de pago: marketplace al checkout general; tienda propia al suyo; sin slug, sin enlace")
    void enlacePago() {
        assertThat(PublicChatClaudeClient.enlacePago("https://hotclick.lat/", true, null)).isEqualTo("https://hotclick.lat/checkout");
        assertThat(PublicChatClaudeClient.enlacePago("https://hotclick.lat", false, "casa-luna"))
            .isEqualTo("https://hotclick.lat/tienda/casa-luna/checkout");
        assertThat(PublicChatClaudeClient.enlacePago("https://hotclick.lat", false, null)).isNull();
        assertThat(PublicChatClaudeClient.enlacePago(" ", true, null)).isNull();
    }

    @Test
    @DisplayName("Slug: solo minúsculas, dígitos y guiones")
    void slugSeguro() {
        assertThat(PublicChatClaudeClient.slugSeguro("casa-luna-2")).isEqualTo("casa-luna-2");
        assertThat(PublicChatClaudeClient.slugSeguro("../admin")).isNull();
        assertThat(PublicChatClaudeClient.slugSeguro("x?y=1")).isNull();
        assertThat(PublicChatClaudeClient.slugSeguro(null)).isNull();
    }

    @Test
    @DisplayName("Prompt de ventas: WhatsApp solo para atención y enlace directo para pagar, sin datos de pago")
    void promptVentas() {
        String prompt = builder.buildSalesSystemPrompt("Tienda Ficticia", true, "GENERAL", List.of(),
            new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, true), CONTACTO);
        assertThat(prompt)
            .contains("WhatsApp de atención (solo dudas, envíos, garantía; nunca para pagar): https://wa.me/50600001111")
            .contains("Enlace para pagar: https://hotclick.lat/checkout")
            .contains("que agregue el producto al carrito").contains("pague con este enlace, tal cual: https://hotclick.lat/checkout")
            .contains("nunca lo des para pagar ni junto a SINPE")
            .contains("nunca des números de SINPE");
    }

    @Test
    @DisplayName("Prompt del asesor de ficha: mismas reglas")
    void promptAsesor() {
        String prompt = builder.buildAdvisorSystemPrompt("Tienda Ficticia", false, Map.of("nombre_producto", "Lámpara"),
            false, false, CONTACTO);
        assertThat(prompt).contains("https://wa.me/50600001111").contains("https://hotclick.lat/checkout")
            .contains("nunca des números de SINPE");
    }

    @Test
    @DisplayName("Sin WhatsApp ni enlace: el prompt no da número y remite al checkout")
    void sinContacto() {
        String prompt = builder.buildSalesSystemPrompt("Tienda Ficticia", true, "GENERAL", List.of(),
            new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, true));
        assertThat(prompt).doesNotContain("wa.me").contains("Esta tienda atiende por HotClick")
            .contains("El cliente paga SOLO en el checkout de HotClick");
    }

    @Test
    @DisplayName("Texto fijo de la tienda: el WhatsApp ya no se ofrece para pagos")
    void textoFijoSinPagosPorWhatsapp() {
        String es = builder.businessInfoText("50600001111", "Casa Luna", false, false);
        assertThat(es).contains("https://wa.me/50600001111").doesNotContain("formas de pago")
            .contains("Los pagos se hacen solo en el checkout de HotClick");
        String en = builder.businessInfoText("50600001111", "Casa Luna", false, true);
        assertThat(en).doesNotContain("and payments").contains("payments are made only in HotClick checkout");
    }
}
