package com.hotclick.service.extraccion;

import com.hotclick.controller.ExtraccionController;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.BccrService;
import com.hotclick.service.ExtraccionService;
import com.hotclick.service.GeminiService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import com.hotclick.service.ai.CupoIaHerramientas;
import com.hotclick.service.moderacion.JpegConExifParaPruebas;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El cupo se devuelve cuando el proveedor no responde, con los servicios reales que se tragan el error. */
class CupoIaProveedorCaidoTest {

    private final RestTemplate http = mock(RestTemplate.class);
    private final CupoIaHerramientas cupo = mock(CupoIaHerramientas.class);

    private ExtraccionGeminiDetalleExtractor extractorClaude() {
        GeminiService claude = new GeminiService();
        ReflectionTestUtils.setField(claude, "apiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(claude, "restTemplate", http);
        ReflectionTestUtils.setField(claude, "usoRegistrador", mock(ClaudeUsoRegistrador.class));
        var extractor = new ExtraccionGeminiDetalleExtractor();
        ReflectionTestUtils.setField(extractor, "geminiService", claude);
        return extractor;
    }

    private void httpResponde(ResponseEntity<Map> respuesta) {
        when(http.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class))).thenReturn(respuesta);
    }

    @Test
    void claudeCaidoSeMarcaYRespuestaInservibleNo() {
        when(http.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class)))
            .thenThrow(new ResourceAccessException("timeout"));
        var caido = new ExtraccionService.DetallesProducto();
        extractorClaude().aplicarGemini(caido, new GoogleVisionService.VisionResult(), List.of("aW1n"), 7L);
        assertThat(caido.proveedorIaFallo).isTrue();

        org.mockito.Mockito.reset(http);
        httpResponde(ResponseEntity.ok(Map.of("content", List.of(Map.of("type", "text", "text", "no es json")))));
        var inservible = new ExtraccionService.DetallesProducto();
        extractorClaude().aplicarGemini(inservible, new GoogleVisionService.VisionResult(), List.of("aW1n"), 7L);
        assertThat(inservible.proveedorIaFallo).isFalse();
    }

    private ExtraccionController controlador(ExtraccionService servicio, GoogleVisionService vision) {
        var controller = new ExtraccionController();
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        RateLimiter limitador = mock(RateLimiter.class);
        when(limitador.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "rateLimiter", limitador);
        ReflectionTestUtils.setField(controller, "cupoIa", cupo);
        ReflectionTestUtils.setField(controller, "visionService", vision);
        ReflectionTestUtils.setField(controller, "extraccionService", servicio);
        return controller;
    }

    private static MockMultipartFile foto() throws Exception {
        return new MockMultipartFile("imagen", "f.jpg", "image/jpeg", JpegConExifParaPruebas.jpeg(100, 100));
    }

    @Test
    void visionCaidaDevuelveElCupoUnaVezEnAnalizar() throws Exception {
        var vision = new GoogleVisionService(http);
        ReflectionTestUtils.setField(vision, "apiKey", "clave-de-prueba");
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class)))
            .thenThrow(new ResourceAccessException("timeout"));
        var precios = new ExtraccionPrecioExtractor();
        ReflectionTestUtils.setField(precios, "bccrService", mock(BccrService.class));
        var servicio = new ExtraccionService();
        ReflectionTestUtils.setField(servicio, "extraccionPrecioExtractor", precios);

        var r = controlador(servicio, vision).analizar(foto(), null);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(cupo, times(1)).devolver(7L);
    }

    @Test
    void detallesDevuelveSoloSiElProveedorFalloOLaExtraccionRevienta() throws Exception {
        var servicio = mock(ExtraccionService.class);
        var controller = controlador(servicio, mock(GoogleVisionService.class));
        var ok = new ExtraccionService.DetallesProducto();
        when(servicio.extraerDetallesProducto(any(), any(), any())).thenReturn(ok);
        controller.detallesProducto(List.of(foto()));
        verify(cupo, never()).devolver(7L);

        ok.proveedorIaFallo = true;
        controller.detallesProducto(List.of(foto()));
        verify(cupo, times(1)).devolver(7L);

        when(servicio.extraerDetallesProducto(any(), any(), any())).thenThrow(new IllegalStateException("x"));
        var r = controller.detallesProducto(List.of(foto()));
        assertThat(r.getStatusCode().value()).isEqualTo(500);
        verify(cupo, times(2)).devolver(7L);
    }
}
