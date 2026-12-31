package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.ExtraccionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tope de IA distribuido: el conteo vive en hot_click_rate_limit_tb (llave por empresa vía
 * {@code RateLimiter}), no en un cache local del controlador. Fail-open intacto.
 */
@DisplayName("checkAiRateLimit | limitador distribuido por empresa")
class ExtraccionControllerRateLimitTest {

    private static final String LLAVE = "empresa:7:ia:analisis:min";

    private final RateLimiter rateLimiter = mock(RateLimiter.class);
    private final ExtraccionService servicio = mock(ExtraccionService.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private final ExtraccionController controller = new ExtraccionController();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "extraccionService", servicio);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "rateLimiter", rateLimiter);
        when(scope.getCurrentEmpresaId()).thenReturn(7L);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(7L);
    }

    @Test
    @DisplayName("tope alcanzado (tryAcquire=false) → 429 con el mismo mensaje y sin llamar al servicio")
    void topeAlcanzado_429() {
        when(rateLimiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(false);

        var r = controller.buscarPorNombre(Map.of("nombre", "silla"));

        assertThat(r.getStatusCode().value()).isEqualTo(429);
        assertThat(((ResponseDTO) r.getBody()).getMessage())
            .isEqualTo("Límite de análisis IA alcanzado (10/minuto). Esperá un momento e intentá de nuevo.");
        verify(rateLimiter).tryAcquire(LLAVE, 10, 60);
        verify(servicio, never()).extraerPorNombre(anyString());
    }

    @Test
    @DisplayName("dentro del tope (tryAcquire=true) → sigue al servicio")
    void dentroDelTope_sigueAlServicio() {
        when(rateLimiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);

        var r = controller.buscarPorNombre(Map.of("nombre", "silla"));

        assertThat(r.getStatusCode().is2xxSuccessful()).isTrue();
        verify(rateLimiter).tryAcquire(LLAVE, 10, 60);
        verify(servicio).extraerPorNombre("silla");
    }
}
