package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * QA B-10 (también en producción): abrir o recargar /caja o /caja/historial daba 401 y pantalla en blanco, como
 * pasaba con /plataforma (ver PlataformaSpaTest). Las rutas de página de la caja sirven index.html; los datos del
 * POS siguen por /api/pos/**, que exige sesión.
 */
@DisplayName("SPA /caja: entrada directa sirve index.html; /api/pos sigue protegida")
class CajaSpaTest extends BaseIntegrationTest {

    @ParameterizedTest
    @ValueSource(strings = {"/caja", "/caja/", "/caja/caja", "/caja/historial"})
    @DisplayName("Sin sesión, la página carga el SPA (200, index.html)")
    void paginasSirvenIndex(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/caja", "/caja/historial"})
    @DisplayName("También sin Accept text/html (recarga, prefetch, curl)")
    void sinAcceptHtml(String ruta) throws Exception {
        mockMvc.perform(get(ruta)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
    }

    @ParameterizedTest
    @CsvSource({"/pos,/caja", "/pos/,/caja", "/pos/caja,/caja/caja", "/pos/historial,/caja/historial",
        "/pos/caja/,/caja/caja", "/pos/historial/,/caja/historial", "/pos/caja?utm_source=x,/caja/caja?utm_source=x"})
    @DisplayName("Las direcciones viejas /pos redirigen a la caja, también sin sesión")
    void direccionesViejasRedirigen(String vieja, String destino) throws Exception {
        mockMvc.perform(get(vieja).accept(MediaType.TEXT_HTML))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl(destino));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/pos/caja/activo","/api/pos/caja/historial"})
    @DisplayName("La API de la caja sigue exigiendo sesión (401)")
    void apiSigueProtegida(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept(MediaType.TEXT_HTML, MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
    }
}
