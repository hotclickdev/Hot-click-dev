package com.hotclick.service.catalogo;

import com.hotclick.dto.ProductoExtraidoDto;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import com.hotclick.service.ai.CupoIaHerramientas;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** La lectura no pasa del plazo de la petición y, cuando queda incompleta, se avisa por todas las vías. */
class CatalogoLecturaPlazoTest {

    private static final String URL = "https://tienda.ejemplo.com/catalogo";

    private final CupoIaHerramientas cupo = mock(CupoIaHerramientas.class);
    private final RestTemplate claude = mock(RestTemplate.class);

    private CatalogoClaudeClient cliente() {
        CatalogoClaudeClient client = new CatalogoClaudeClient(
            mock(CatalogoClaudeResponseParser.class), mock(ClaudeUsoRegistrador.class), cupo);
        ReflectionTestUtils.setField(client, "rest", claude);
        ReflectionTestUtils.setField(client, "apiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(client, "model", "modelo-de-prueba");
        return client;
    }

    private static HttpURLConnection conexionPreparada() throws Exception {
        HttpURLConnection conexion = (HttpURLConnection) URI.create(URL).toURL().openConnection();
        new CatalogoClaudeClient.EsperaSegunPlazo().prepareConnection(conexion, "POST");
        return conexion;
    }

    /** Extractor con la descarga fija; {@code restanteMs} es el plazo que queda al terminar de descargar. */
    private static CatalogoUrlExtractor extractor(CatalogoClaudeClient client,
                                                  CatalogoHeadlessBrowserRenderer navegador, int restanteMs) {
        return new CatalogoUrlExtractor(client, navegador) {
            @Override
            String descargarHtml(String rawUrl) {
                PlazoLectura.iniciar(restanteMs);
                return "<html><body>catálogo</body></html>";
            }
        };
    }

    @Test
    @DisplayName("la espera de cada llamada queda por debajo de los 120 s del proxy y se acorta con el plazo")
    void esperaSegunPlazo() throws Exception {
        assertThat(conexionPreparada().getReadTimeout()).isEqualTo(PlazoLectura.TOTAL_MS).isLessThan(120_000);
        try (PlazoLectura plazo = PlazoLectura.iniciar(30_000)) {
            assertThat(conexionPreparada().getReadTimeout()).isBetween(1, 30_000);
        }
        assertThat(PlazoLectura.restanteMs()).isEqualTo(PlazoLectura.TOTAL_MS);
    }

    @Test
    @DisplayName("sin plazo para otra llamada: avisa y no gasta consulta")
    void sinPlazoNoReserva() {
        CatalogoClaudeClient client = cliente();
        try (PlazoLectura plazo = PlazoLectura.iniciar(1_000)) {
            assertThatThrownBy(() -> client.extraerConClaude("texto", "página web", 7L))
                .isInstanceOf(RespuestaIaCortadaException.class)
                .hasMessageContaining("tardó más");
        }
        verifyNoInteractions(cupo, claude);
    }

    @Test
    @DisplayName("la IA no responde a tiempo: aviso claro y la consulta se devuelve")
    void esperaAgotada() {
        when(claude.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
            .thenThrow(new ResourceAccessException("I/O", new SocketTimeoutException("Read timed out")));
        CatalogoClaudeClient client = cliente();

        assertThatThrownBy(() -> client.extraerConClaude("texto", "página web", 7L))
            .isInstanceOf(RespuestaIaCortadaException.class)
            .hasMessageContaining("tardó más");
        verify(cupo).devolver(7L);
    }

    @Test
    @DisplayName("vía URL con navegador: la respuesta incompleta llega al usuario, no «0 productos»")
    void navegadorRespuestaCortada() throws Exception {
        CatalogoClaudeClient client = mock(CatalogoClaudeClient.class);
        CatalogoHeadlessBrowserRenderer navegador = mock(CatalogoHeadlessBrowserRenderer.class);
        when(navegador.navegadorDisponible()).thenReturn(true);
        when(navegador.renderizarConNavegador(URL)).thenReturn("<html><body>muchos productos</body></html>");
        when(client.extraerConClaude(anyString(), anyString(), eq(7L)))
            .thenReturn(List.<ProductoExtraidoDto>of())
            .thenThrow(new RespuestaIaCortadaException());
        CatalogoUrlExtractor extractor = extractor(client, navegador, PlazoLectura.TOTAL_MS);

        assertThatThrownBy(() -> extractor.extraerDeUrl(URL, 7L))
            .isInstanceOf(RespuestaIaCortadaException.class)
            .hasMessageContaining("demasiado grande");
    }

    @Test
    @DisplayName("sin plazo para el peor caso del navegador: avisa y no lo arranca")
    void navegadorSinMargen() throws Exception {
        CatalogoClaudeClient client = mock(CatalogoClaudeClient.class);
        CatalogoHeadlessBrowserRenderer navegador = mock(CatalogoHeadlessBrowserRenderer.class);
        when(navegador.navegadorDisponible()).thenReturn(true);
        when(client.extraerConClaude(anyString(), anyString(), eq(7L)))
            .thenReturn(List.<ProductoExtraidoDto>of());
        CatalogoUrlExtractor extractor = extractor(client, navegador, 50_000);

        assertThatThrownBy(() -> extractor.extraerDeUrl(URL, 7L))
            .isInstanceOf(RespuestaIaCortadaException.class)
            .hasMessageContaining("tardó más");
        verify(navegador, never()).renderizarConNavegador(anyString());
    }
}
