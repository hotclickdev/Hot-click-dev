package com.hotclick.service.ai;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.AiQuotaService.ResultadoReserva;
import com.hotclick.service.ai.CupoIaHerramientas.Herramienta;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Cupo de extracción e importación: tope diario por negocio más el cupo mensual del plan. */
class CupoIaHerramientasTest {

    private final AiQuotaService cuota = mock(AiQuotaService.class);
    private final RateLimiter limiter = mock(RateLimiter.class);
    private final CupoIaHerramientas cupo = new CupoIaHerramientas(cuota, limiter, 3, 5);

    private void hayLugarHoy() {
        when(limiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(true);
    }

    @Test
    void conCupoReservaEnElPlanDelNegocio() {
        hayLugarHoy();
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.OK);
        assertThatCode(() -> cupo.reservar(7L, Herramienta.EXTRACCION)).doesNotThrowAnyException();
        verify(limiter).tryAcquireEstricto("empresa:7:ia:extraccion:diario", 3, 86_400);
        verify(cuota).reservar(7L);
    }

    @Test
    void topeDiarioAgotadoNoGastaElCupoMensual() {
        when(limiter.tryAcquireEstricto("empresa:7:ia:importacion:diario", 5, 86_400)).thenReturn(false);
        assertThatThrownBy(() -> cupo.reservar(7L, Herramienta.IMPORTACION))
            .isInstanceOf(PlanLimitException.class).hasMessage(ResultadoReserva.TOPE_DIARIO.mensajeUsuario());
        verify(cuota, never()).reservar(anyLong());
    }

    @Test
    void planSinConsultasSeNiega() {
        hayLugarHoy();
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.SIN_PLAN);
        assertThatThrownBy(() -> cupo.reservar(7L, Herramienta.EXTRACCION))
            .isInstanceOf(PlanLimitException.class).hasMessage(ResultadoReserva.SIN_PLAN.mensajeUsuario());
    }

    @Test
    void cupoMensualAgotadoSeNiega() {
        hayLugarHoy();
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.CUOTA_MENSUAL_AGOTADA);
        assertThatThrownBy(() -> cupo.reservar(7L, Herramienta.IMPORTACION)).isInstanceOf(PlanLimitException.class);
    }

    @Test
    void adminDePlataformaSoloTieneTopeDiario() {
        hayLugarHoy();
        cupo.reservar(null, Herramienta.IMPORTACION);
        verify(limiter).tryAcquireEstricto("empresa:plataforma:ia:importacion:diario", 5, 86_400);
        verifyNoInteractions(cuota);
    }

    @Test
    void topeEnCeroDesactivaElTopeDiario() {
        CupoIaHerramientas sinTope = new CupoIaHerramientas(cuota, limiter, 0, 0);
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.OK);
        sinTope.reservar(7L, Herramienta.EXTRACCION);
        verifyNoInteractions(limiter);
    }
}
