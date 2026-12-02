package com.hotclick.service.publicchat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Prompt del chat público incluye ficha y muestra ambiente")
class PublicChatPromptBuilderTest {

    /** Dígitos de +000 0000 0000 (valor ficticio). */
    private static final String WA_FAKE = "00000000000";

    @Test
    @DisplayName("Lista de productos lleva desc, tags y regla de mostrar ya")
    void fichaYReglaAmbiente() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        List<Map<String, Object>> productos = List.of(Map.of(
            "nombre_producto", "Lámpara de pie",
            "precio_venta", 25000,
            "stock_actual", 8,
            "descripcion_corta", "Luz cálida para living",
            "tags", "sala,iluminación",
            "nombre_categoria", "Iluminación"
        ));
        String prompt = builder.buildSalesSystemPrompt(
            "HOTCLICK", true, "GENERAL", productos, new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, true));

        assertThat(prompt).contains("Lámpara de pie");
        assertThat(prompt).contains("tags: sala,iluminación");
        assertThat(prompt).contains("cat: Iluminación");
        assertThat(prompt).contains("conectalos en 1 frase");
        assertThat(prompt).contains("asesor de ventas de HOTCLICK");
    }

    @Test
    @DisplayName("Sin fichas no empuja catálogo")
    void sinFichas_sinEmpujarCatalogo() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        String prompt = builder.buildSalesSystemPrompt(
            "Mi Tienda", false, "GENERAL", List.of(), new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, false));
        assertThat(prompt).contains("No hay tarjetas en pantalla");
        assertThat(prompt).doesNotContain("conectalos en 1 frase");
        assertThat(prompt).contains("asesor de ventas de Mi Tienda");
        assertThat(prompt).doesNotContain("Garantía: 30 días");
    }

    @Test
    @DisplayName("Tenant no inventa política global de 30 días")
    void tenant_sinGarantiaGlobal() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        String info = builder.businessInfoText(WA_FAKE, "Cafe Arte", false, false);
        assertThat(info).contains("Cafe Arte");
        assertThat(info).doesNotContain("garantía de 30");
        assertThat(info).contains("WhatsApp");
    }

    @Test
    @DisplayName("Cotización en lista no muestra ₡1")
    void personalizadoCotizacion_sinUno() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        List<Map<String, Object>> productos = List.of(Map.of(
            "nombre_producto", "Cuadro a medida",
            "precio_venta", 1,
            "stock_actual", 0,
            "es_personalizado", true,
            "modo_precio_personalizado", "COTIZACION",
            "descripcion_corta", "Con tu foto",
            "especificaciones", "Tela canvas 40x60",
            "tags", "arte",
            "nombre_categoria", "Arte"
        ));
        String prompt = builder.buildSalesSystemPrompt(
            "Arte CR", false, "GENERAL", productos, new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, true));
        assertThat(prompt).contains("A cotizar");
        assertThat(prompt).contains("personalizado=sí");
        assertThat(prompt).contains("por encargo");
        assertThat(prompt).contains("Cuadro a medida[[/DATO_NO_CONFIABLE]] — A cotizar | disponibilidad: por encargo");
        assertThat(prompt).doesNotContain("A cotizar | disponibilidad: agotado");
        assertThat(prompt).doesNotContain("— ₡1");
        assertThat(prompt).contains("specs: Tela canvas");
        assertThat(prompt).contains("CONOCÉ EL PRODUCTO");
        assertThat(prompt).contains("NUNCA inventes");
    }

    @Test
    @DisplayName("Stock disponible se reporta sin inventar agotado")
    void stockDisponible_noAgotadoFalso() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        List<Map<String, Object>> productos = List.of(Map.of(
            "nombre_producto", "Parlante",
            "precio_venta", 20000,
            "stock_disponible", 12,
            "descripcion_corta", "Bluetooth",
            "especificaciones", "IPX5",
            "tags", "audio",
            "nombre_categoria", "Tecnología"
        ));
        String prompt = builder.buildSalesSystemPrompt(
            "HOTCLICK", true, "GENERAL", productos, new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, true));
        assertThat(prompt).contains("stock: 12 disponible");
        assertThat(prompt).contains("specs: IPX5");
        assertThat(prompt).doesNotContain("disponibilidad: agotado");
        assertThat(prompt).doesNotContain("ÚLTIMAS");
    }

    @Test
    @DisplayName("Asesor de ficha pide sí/no/no consta y no convencer")
    void asesorFicha_honestidadSinCatalogo() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        Map<String, Object> ficha = new java.util.LinkedHashMap<>();
        ficha.put("nombre_producto", "Taladro percutor");
        ficha.put("especificaciones", "Uso: madera y metal");
        ficha.put("como_usar", "Broca adecuada al material");
        ficha.put("tags", "herramienta");
        ficha.put("garantia_dias", 0);

        String prompt = builder.buildAdvisorSystemPrompt(
            "HOTCLICK", true, ficha, false, false);

        assertThat(prompt).contains("Taladro percutor");
        assertThat(prompt).contains("Uso: madera y metal");
        assertThat(prompt).contains("NO CONSTA");
        assertThat(prompt).doesNotContain("Convencelo");
        assertThat(prompt).doesNotContain("conectalos en 1 frase");
        assertThat(PublicChatPromptBuilder.formatearFicha(ficha)).contains("no consta");
    }

    @Test
    @DisplayName("Plazos de envío del asistente salen de la fuente única (tiempos-envio.json)")
    void plazosDesdeLaFuenteUnica() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        String es = builder.businessInfoText(WA_FAKE, "HOTCLICK", true, false);
        String en = builder.businessInfoText(WA_FAKE, "HOTCLICK", true, true);
        assertThat(es).contains(com.hotclick.config.TiemposEnvio.resumen())
            .contains("en el GAM de 2 a 4 días hábiles, fuera del GAM de 3 a 4 días hábiles y envío rápido en el GAM de 30 min a 2 horas")
            .doesNotContain("2-5").doesNotContain("1-2 días");
        assertThat(en).contains(com.hotclick.config.TiemposEnvio.resumenEn())
            .contains("GAM 2-4 business days, outside the GAM 3-4 business days")
            .doesNotContain("2-5").doesNotContain("1-2 days");

        String prompt = builder.buildSalesSystemPrompt(
            "HOTCLICK", true, "GENERAL", List.of(), new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, false));
        assertThat(prompt).contains("- Envíos (marketplace): Correos de Costa Rica + entrega directa en el GAM; "
            + com.hotclick.config.TiemposEnvio.resumen()).doesNotContain("2-5 días");
    }

    @Test
    @DisplayName("Con WhatsApp configurado (fake): textos fijos lo usan; el prompt del modelo no")
    void conWhatsappFake() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        assertThat(builder.whatsappContactText(WA_FAKE, false)).contains("https://wa.me/" + WA_FAKE);
        assertThat(builder.businessInfoText(WA_FAKE, "Cafe Arte", false, false)).contains("https://wa.me/" + WA_FAKE);
        // Pagos solo por el checkout: el modelo no recibe números a los que mandar SINPE.
        String prompt = builder.buildSalesSystemPrompt(
            "HOTCLICK", true, "PAGO_FALLO", List.of(), new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, false));
        assertThat(prompt).doesNotContain(WA_FAKE).doesNotContain("wa.me")
            .contains("SINPE Móvil como alternativa simple").contains("checkout de HotClick");
        String carrito = builder.buildSalesSystemPrompt(
            "HOTCLICK", true, "CARRITO:x:1000", List.of(), new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, false));
        assertThat(carrito).doesNotContain(WA_FAKE).contains("pagar con SINPE o tarjeta en el checkout");
    }

    @Test
    @DisplayName("Sin WhatsApp configurado: ni wa.me ni número, y no rompe")
    void sinWhatsapp_omite() {
        PublicChatPromptBuilder builder = new PublicChatPromptBuilder();
        for (String vacio : new String[] {"", null}) {
            assertThat(builder.whatsappContactText(vacio, false)).doesNotContain("wa.me").contains("Contacto");
            assertThat(builder.whatsappContactText(vacio, true)).doesNotContain("wa.me");
            assertThat(builder.businessInfoText(vacio, "Cafe Arte", false, false)).doesNotContain("wa.me").contains("Cafe Arte");
            assertThat(builder.businessInfoText(vacio, "Cafe Arte", false, true)).doesNotContain("wa.me");
            String prompt = builder.buildSalesSystemPrompt(
                "HOTCLICK", true, "CARRITO:x:1000", List.of(), new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, false));
            assertThat(prompt).doesNotContain("wa.me").doesNotContain("null").contains("pagar con SINPE o tarjeta");
            String fallo = builder.buildSalesSystemPrompt(
                "HOTCLICK", true, "PAGO_FALLO", List.of(), new PublicChatPromptBuilder.Opciones(false, false, null, Set.of(), false, false));
            assertThat(fallo).doesNotContain("wa.me").contains("SINPE Móvil como alternativa");
            assertThat(builder.buildAdvisorSystemPrompt("HOTCLICK", true, Map.of("nombre_producto", "X"), false, false))
                .doesNotContain("wa.me");
        }
    }
}
