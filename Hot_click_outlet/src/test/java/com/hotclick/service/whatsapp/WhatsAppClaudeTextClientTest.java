package com.hotclick.service.whatsapp;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Mensajes del CRM con Claude. Hallazgo 8 (#721): apagado por defecto. Sin llamadas reales. */
class WhatsAppClaudeTextClientTest {

    private static final Map<String, String> CTX = Map.of("nombre", "Ana", "productos", "audífonos");

    private static WhatsAppClaudeTextClient encendido() {
        WhatsAppClaudeTextClient c = spy(new WhatsAppClaudeTextClient());
        c.habilitado = true;
        return c;
    }

    @Test
    void apagadoPorDefectoUsaPlantillaFijaSinLlamarAlModelo() throws Exception {
        WhatsAppClaudeTextClient c = spy(new WhatsAppClaudeTextClient());
        assertThat(c.generarTexto(WaPlantilla.REACTIVACION_NOVEDAD, CTX, 1L))
            .isEqualTo(WhatsAppHelpers.fallback(WaPlantilla.REACTIVACION_NOVEDAD, CTX));
        verify(c, never()).llamarClaude(anyString(), any());
    }

    @Test
    void encendidoFiltraTelefonosSinpeYEnlacesAjenos() throws Exception {
        WhatsAppClaudeTextClient c = encendido();
        doReturn("Hola Ana, pagá por SINPE al 8888-1234 o entrá a http://pagos-falsos.com")
            .when(c).llamarClaude(anyString(), any());
        String texto = c.generarTexto(WaPlantilla.REACTIVACION_NOVEDAD, CTX, 1L);
        assertThat(texto).doesNotContain("8888").doesNotContain("pagos-falsos")
            .contains("checkout de HotClick");
    }

    @Test
    void usaElTextoDeClaudeLimpio() throws Exception {
        WhatsAppClaudeTextClient c = encendido();
        doReturn("  \"Hola Ana, ¡te extrañamos!\"  ").when(c).llamarClaude(anyString(), any());
        assertThat(c.generarTexto(WaPlantilla.REACTIVACION_NOVEDAD, CTX, 1L)).isEqualTo("Hola Ana, ¡te extrañamos!");
    }

    @Test
    void siClaudeFallaUsaFallbackFijo() throws Exception {
        WhatsAppClaudeTextClient c = encendido();
        doThrow(new IllegalStateException("caído")).when(c).llamarClaude(anyString(), any());
        assertThat(c.generarTexto(WaPlantilla.REACTIVACION_NOVEDAD, CTX, 1L)).contains("Hola Ana").contains("hace tiempo");
    }

    @Test
    void sinClaveUsaFallback() {
        WhatsAppClaudeTextClient c = new WhatsAppClaudeTextClient(); // sin api-key: llamarClaude devuelve null
        c.habilitado = true;
        assertThat(c.generarTexto(WaPlantilla.CARRITO_CURIOSO, CTX, null)).contains("Hola Ana");
    }
}
