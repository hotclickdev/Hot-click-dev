package com.hotclick.service.extraccion;

import com.hotclick.service.ExtraccionService;
import com.hotclick.service.GeminiService;
import com.hotclick.service.GoogleVisionService.VisionResult;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Gemini: solo una caída real (excepción o sin clave) marca fallo del proveedor; «sin resultado» no. */
class ExtraccionGeminiDetalleExtractorTest {

    private final GeminiService gemini = mock(GeminiService.class);
    private final ExtraccionGeminiDetalleExtractor extractor = new ExtraccionGeminiDetalleExtractor();

    ExtraccionGeminiDetalleExtractorTest() {
        ReflectionTestUtils.setField(extractor, "geminiService", gemini);
    }

    @Test
    void sinRespuestaDeGeminiPeroConfiguradoNoEsFalloDelProveedor() {
        when(gemini.estaConfigurada()).thenReturn(true);
        when(gemini.analizarProducto(anyList(), eq(7L))).thenReturn(null);
        var d = new ExtraccionService.DetallesProducto();

        extractor.aplicarGemini(d, new VisionResult(), List.of("aW1n"), 7L);

        assertThat(d.proveedorFallo).isFalse();
    }

    @Test
    void siGeminiLanzaEsFalloDelProveedor() {
        when(gemini.estaConfigurada()).thenReturn(true);
        when(gemini.analizarProducto(anyList(), eq(7L))).thenThrow(new RuntimeException("caído"));
        var d = new ExtraccionService.DetallesProducto();

        extractor.aplicarGemini(d, new VisionResult(), List.of("aW1n"), 7L);

        assertThat(d.proveedorFallo).isTrue();
    }

    @Test
    void visionCaidoYGeminiSinRespuestaEsFalloDelProveedor() {
        when(gemini.estaConfigurada()).thenReturn(true);
        when(gemini.analizarProducto(anyList(), eq(7L))).thenReturn(null);
        var d = new ExtraccionService.DetallesProducto();
        var vision = new VisionResult();
        vision.fallo = true;

        extractor.aplicarGemini(d, vision, List.of("aW1n"), 7L);

        assertThat(d.proveedorFallo).isTrue();
    }

    @Test
    void sinClaveEsFalloDelProveedor() {
        when(gemini.estaConfigurada()).thenReturn(false);
        when(gemini.analizarProducto(anyList(), eq(7L))).thenReturn(null);
        var d = new ExtraccionService.DetallesProducto();

        extractor.aplicarGemini(d, new VisionResult(), List.of("aW1n"), 7L);

        assertThat(d.proveedorFallo).isTrue();
    }
}
