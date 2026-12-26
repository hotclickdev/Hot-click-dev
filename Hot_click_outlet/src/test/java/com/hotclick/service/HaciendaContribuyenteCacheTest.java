package com.hotclick.service;

import com.hotclick.repository.EmpresaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Consulta de contribuyente: caché corta y pausa tras 429 (sin llamar a Hacienda real)")
class HaciendaContribuyenteCacheTest {

    private final RestTemplate rest = mock(RestTemplate.class);
    private final HaciendaContribuyenteService servicio =
        new HaciendaContribuyenteService(rest, mock(EmpresaRepository.class));

    @Test
    @DisplayName("La misma cédula dos veces llama una sola vez a Hacienda")
    void cacheaPorCedula() {
        when(rest.getForObject(anyString(), eq(Map.class), anyString()))
            .thenReturn(Map.of("nombre", "Cliente de Prueba", "situacion", Map.of("estado", "INSCRITO")));
        var a = servicio.consultar("111111111");
        var b = servicio.consultar("1-1111-1111");
        assertThat(a.nombre()).isEqualTo("Cliente de Prueba");
        assertThat(b).isSameAs(a);
        verify(rest, times(1)).getForObject(anyString(), eq(Map.class), anyString());
    }

    @Test
    @DisplayName("429: responde «servicio no disponible», no reintenta y pausa las consultas")
    void tooManyRequestsPausa() {
        when(rest.getForObject(anyString(), eq(Map.class), anyString()))
            .thenThrow(HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "x", new HttpHeaders(), new byte[0], null));
        assertThat(servicio.consultar("111111111").estadoInscripcion()).isEqualTo("SERVICIO_NO_DISPONIBLE");
        assertThat(servicio.consultar("222222222").estadoInscripcion()).isEqualTo("SERVICIO_NO_DISPONIBLE");
        verify(rest, times(1)).getForObject(anyString(), eq(Map.class), anyString());
    }
}
