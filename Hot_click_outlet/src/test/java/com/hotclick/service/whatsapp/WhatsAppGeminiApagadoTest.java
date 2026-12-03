package com.hotclick.service.whatsapp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Hallazgo 8: Gemini en WhatsApp apagado por defecto; si se enciende, la llave va en encabezado. Sin llamadas reales. */
class WhatsAppGeminiApagadoTest {

    private static final Map<String, String> CTX = Map.of("nombre", "Ana", "numeroPedido", "P-1", "total", "1000");

    @Test
    @DisplayName("apagado (por defecto): plantilla fija y ninguna llamada a Gemini aunque haya llave")
    void apagadoUsaPlantillaFija() {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(never(), requestTo(WhatsAppGeminiTextClient.URL_GEMINI));
        WhatsAppGeminiTextClient c = new WhatsAppGeminiTextClient(rest);
        c.geminiKey = "gm-test";

        String texto = c.generarTexto(WaPlantilla.CONFIRMACION_CALIDO, CTX);

        server.verify();
        assertThat(texto).isEqualTo(WhatsAppHelpers.fallback(WaPlantilla.CONFIRMACION_CALIDO, CTX));
    }

    @Test
    @DisplayName("encendido: la llave va en x-goog-api-key y no en la URL")
    void encendidoLlaveEnEncabezado() {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(WhatsAppGeminiTextClient.URL_GEMINI))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("x-goog-api-key", "gm-test"))
            .andRespond(withSuccess("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Hola Ana\"}]}}]}",
                MediaType.APPLICATION_JSON));
        WhatsAppGeminiTextClient c = new WhatsAppGeminiTextClient(rest);
        c.geminiKey = "gm-test";
        c.habilitado = true;

        String texto = c.generarTexto(WaPlantilla.CONFIRMACION_CALIDO, CTX);

        server.verify();
        assertThat(WhatsAppGeminiTextClient.URL_GEMINI).doesNotContain("key=");
        assertThat(texto).isEqualTo("Hola Ana");
    }
}
