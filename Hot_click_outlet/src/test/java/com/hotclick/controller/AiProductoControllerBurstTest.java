package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.AiGenerationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Ficha IA — tope de ráfaga por empresa antes de llamar al servicio")
class AiProductoControllerBurstTest {

    private static final long EMPRESA_ID = 42L;
    private static final String CLAVE = "empresa:" + EMPRESA_ID + ":ia:ficha:burst";

    private AiProductoController controller;
    private AiGenerationService aiGenerationService;
    private RateLimiter rateLimiter;
    private MockMultipartFile imagen;

    @BeforeEach
    void setUp() {
        controller = new AiProductoController();
        aiGenerationService = mock(AiGenerationService.class);
        rateLimiter = mock(RateLimiter.class);

        CompanyScope companyScope = mock(CompanyScope.class);
        when(companyScope.getCurrentEmpresaIdOrOwn()).thenReturn(EMPRESA_ID);

        ReflectionTestUtils.setField(controller, "aiGenerationService", aiGenerationService);
        ReflectionTestUtils.setField(controller, "companyScope", companyScope);
        ReflectionTestUtils.setField(controller, "rateLimiter", rateLimiter);

        imagen = new MockMultipartFile(
            "imagen", "producto.jpg", "image/jpeg", new byte[] { 1, 2, 3 });
    }

    // El mismo false cubre tope alcanzado y base caída: tryAcquireEstricto es fail-closed.
    @Test
    @DisplayName("Sin cupo (o sin poder comprobarlo): 429 y no llama al servicio")
    void topeDeRafaga_responde429SinServicio() {
        when(rateLimiter.tryAcquireEstricto(CLAVE, 10, 300)).thenReturn(false);

        ResponseEntity<ResponseDTO> respuesta = controller.generarFichaConIa(imagen, null, null);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(429);
        assertThat(respuesta.getBody()).isNotNull();
        assertThat(respuesta.getBody().isSuccess()).isFalse();
        assertThat(respuesta.getBody().getMessage())
            .isEqualTo("Demasiadas generaciones en poco tiempo. Esperá un momento.");
        verifyNoInteractions(aiGenerationService);
    }

    @Test
    @DisplayName("Dentro del tope: llama al servicio una sola vez y responde 200")
    void dentroDelTope_llamaAlServicioUnaVez() {
        when(rateLimiter.tryAcquireEstricto(CLAVE, 10, 300)).thenReturn(true);
        when(aiGenerationService.generarFichaProducto(any(), any(), any(), any())).thenReturn(null);

        ResponseEntity<ResponseDTO> respuesta = controller.generarFichaConIa(imagen, "decoracion", "marca");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(respuesta.getBody()).isNotNull();
        assertThat(respuesta.getBody().isSuccess()).isTrue();
        verify(aiGenerationService, times(1)).generarFichaProducto(
            eq(EMPRESA_ID), eq(imagen), eq("decoracion"), eq("marca"));
    }
}
