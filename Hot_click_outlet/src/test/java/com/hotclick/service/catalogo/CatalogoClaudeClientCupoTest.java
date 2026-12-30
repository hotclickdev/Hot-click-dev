package com.hotclick.service.catalogo;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import com.hotclick.service.ai.CupoIaHerramientas;
import com.hotclick.service.ai.CupoIaHerramientas.Herramienta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Importación: cada llamada a Claude gasta cupo antes y registra tokens al negocio. Claude simulado. */
class CatalogoClaudeClientCupoTest {

    private final ClaudeUsoRegistrador registrador = mock(ClaudeUsoRegistrador.class);
    private final CupoIaHerramientas cupo = mock(CupoIaHerramientas.class);
    private final RestTemplate claude = mock(RestTemplate.class);
    private final CatalogoClaudeClient client =
        new CatalogoClaudeClient(mock(CatalogoClaudeResponseParser.class), registrador, cupo);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(client, "rest", claude);
        ReflectionTestUtils.setField(client, "apiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(client, "model", "modelo-de-prueba");
    }

    @Test
    void sinCupoNoLlamaAlProveedor() {
        doThrow(new PlanLimitException("sin cupo")).when(cupo).reservar(7L, Herramienta.IMPORTACION);
        assertThatThrownBy(() -> client.extraerConClaude("texto", "página web", 7L))
            .isInstanceOf(PlanLimitException.class);
        assertThatThrownBy(() -> client.extraerConClaudeVision(List.of(Map.of("type", "text", "text", "x")), 7L))
            .isInstanceOf(PlanLimitException.class);
        verifyNoInteractions(claude, registrador);
    }

    @Test
    void conCupoReservaLlamaYRegistraAlNegocio() throws Exception {
        when(claude.postForEntity(anyString(), any(HttpEntity.class), eq(String.class))).thenReturn(ResponseEntity.ok(
            "{\"content\":[{\"type\":\"text\",\"text\":\"[]\"}],\"usage\":{\"input_tokens\":120,\"output_tokens\":30}}"));

        client.extraerConClaude("texto", "página web", 7L);

        var orden = inOrder(cupo, claude, registrador);
        orden.verify(cupo).reservar(7L, Herramienta.IMPORTACION);
        orden.verify(claude).postForEntity(anyString(), any(HttpEntity.class), eq(String.class));
        ArgumentCaptor<JsonNode> usage = ArgumentCaptor.forClass(JsonNode.class);
        orden.verify(registrador).registrar(eq(7L), usage.capture());
        assertThat(usage.getValue().path("input_tokens").asInt()).isEqualTo(120);
        verify(cupo, never()).devolver(anyLong());
    }

    @Test
    void sinRespuesta2xxDelProveedorSeDevuelveLaConsultaDelMes() {
        when(claude.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
            .thenThrow(new ResourceAccessException("sin conexión"))
            .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE))
            .thenReturn(ResponseEntity.status(HttpStatus.FOUND).build());

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> client.extraerConClaude("texto", "página web", 7L))
                .isInstanceOf(Exception.class);
        }

        verify(cupo, times(3)).devolver(7L);
        verifyNoInteractions(registrador);
    }

    @Test
    void conRespuesta2xxNoSeDevuelveAunqueElContenidoNoSirva() {
        when(claude.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
            .thenReturn(ResponseEntity.ok("no es json"));

        assertThatThrownBy(() -> client.extraerConClaude("texto", "página web", 7L)).isInstanceOf(Exception.class);

        verify(cupo, never()).devolver(anyLong());
    }

    @Test
    void devolverSoloTocaElCupoDelMesNoElTopeDiario() {
        AiQuotaService cuota = mock(AiQuotaService.class);
        RateLimiter topes = mock(RateLimiter.class);
        CupoIaHerramientas real = new CupoIaHerramientas(cuota, topes, 20, 20);

        real.devolver(7L);
        real.devolver(null);

        verify(cuota).devolverConsulta(7L);
        verifyNoMoreInteractions(cuota);
        verifyNoInteractions(topes);
    }

    @Test
    void pdfEscaneadoConElProveedorCaidoDevuelveLaConsultaDeCadaLote() throws Exception {
        when(claude.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
            .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE));
        CatalogoPdfExtractor extractor =
            new CatalogoPdfExtractor(client, mock(PaginasPdfPendientes.class), 100, 32, 1);
        var archivo = pdfEnBlanco(14);

        assertThatThrownBy(() -> extractor.extraerDePdf(archivo, 7L)).isInstanceOf(IllegalArgumentException.class);

        verify(cupo, times(3)).devolver(7L); // 14 páginas = 3 lotes, cada uno con su consulta
    }

    @Test
    void sinClaveNoGastaCupo() {
        ReflectionTestUtils.setField(client, "apiKey", "");
        assertThatThrownBy(() -> client.extraerConClaude("texto", "página web", 7L))
            .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(cupo, claude);
    }

    @Test
    void pdfEscaneadoSinCupoAvisaDelCupoYNoInventaOtroError() throws Exception {
        CatalogoClaudeClient sinCupo = mock(CatalogoClaudeClient.class);
        when(sinCupo.extraerConClaudeVision(org.mockito.ArgumentMatchers.anyList(), eq(7L)))
            .thenThrow(new PlanLimitException("sin cupo"));
        CatalogoPdfExtractor extractor =
            new CatalogoPdfExtractor(sinCupo, mock(PaginasPdfPendientes.class), 100, 32, 1);
        var archivo = pdfEnBlanco(14);

        assertThatThrownBy(() -> extractor.extraerDePdf(archivo, 7L)).isInstanceOf(PlanLimitException.class);
        verify(sinCupo).extraerConClaudeVision(org.mockito.ArgumentMatchers.anyList(), eq(7L)); // no insiste con más lotes
    }

    private static org.springframework.mock.web.MockMultipartFile pdfEnBlanco(int paginas) throws Exception {
        try (var pdf = new org.apache.pdfbox.pdmodel.PDDocument();
             var out = new java.io.ByteArrayOutputStream()) {
            for (int i = 0; i < paginas; i++) pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            pdf.save(out);
            return new org.springframework.mock.web.MockMultipartFile("archivo", "c.pdf", "application/pdf", out.toByteArray());
        }
    }
}
