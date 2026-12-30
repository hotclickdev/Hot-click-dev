package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.repository.AiUsoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.RateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.hotclick.service.AiQuotaService.ResultadoReserva.CUOTA_MENSUAL_AGOTADA;
import static com.hotclick.service.AiQuotaService.ResultadoReserva.OK;
import static com.hotclick.service.AiQuotaService.ResultadoReserva.SIN_PLAN;
import static com.hotclick.service.AiQuotaService.ResultadoReserva.TOPE_DIARIO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** QA copiloto H4 (devolver la consulta), H5 (plan ilimitado cuenta y tiene tope diario) y H7 (mensaje cuota 0). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Copiloto: devolución de consulta, tope diario del plan ilimitado y mensajes de cuota")
class AiQuotaDevolucionTest {

    @Mock EmpresaRepository empresaRepository;
    @Mock AiUsoRepository aiUsoRepository;
    @Mock RateLimiter rateLimiter;
    @Mock FeatureFlagService featureFlagService;

    @InjectMocks AiQuotaService service;

    private Empresa conPlan(long id, String planSaas, int maxCreditos) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setPlanSaas(planSaas);
        Plan p = mock(Plan.class);
        when(p.getMaxCreditosAi()).thenReturn(maxCreditos);
        when(p.getNombre()).thenReturn(planSaas);
        e.setPlan(p);
        when(empresaRepository.findById(id)).thenReturn(Optional.of(e));
        return e;
    }

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "topeDiarioIlimitado", 300);
    }

    // ── H5 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("H5: plan ilimitado cuenta cada llamada (antes salía sin sumar)")
    void ilimitadoCuentaLlamadas() {
        conPlan(1L, "NEGOCIO_PLUS", -1);
        when(rateLimiter.tryAcquireEstricto("empresa:1:ai:diario", 300, 86_400)).thenReturn(true);

        assertThat(service.reservar(1L)).isEqualTo(OK);

        verify(aiUsoRepository).upsertIncrement(eq(1L), anyInt(), anyInt(), eq(1), eq(0), eq(0), eq(0L), eq(0L));
        verify(aiUsoRepository, never()).reservarSlot(anyLong(), anyInt(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("H5: pasado el tope diario se niega con mensaje claro y no se cuenta")
    void ilimitadoTopeDiario() {
        conPlan(1L, "NEGOCIO_PLUS", -1);
        when(rateLimiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(false);

        assertThat(service.reservar(1L)).isEqualTo(TOPE_DIARIO);
        assertThat(TOPE_DIARIO.mensajeUsuario()).contains("tope diario");
        verify(aiUsoRepository, never()).upsertIncrement(anyLong(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("H5: el tope diario es configurable (propiedad); 0 lo desactiva")
    void topeConfigurable() {
        conPlan(1L, "NEGOCIO_PLUS", -1);
        ReflectionTestUtils.setField(service, "topeDiarioIlimitado", 25);
        when(rateLimiter.tryAcquireEstricto("empresa:1:ai:diario", 25, 86_400)).thenReturn(true);
        assertThat(service.reservar(1L)).isEqualTo(OK);

        ReflectionTestUtils.setField(service, "topeDiarioIlimitado", 0);
        assertThat(service.reservar(1L)).isEqualTo(OK);
        verify(rateLimiter, times(1)).tryAcquireEstricto(anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("H5: el plan interno ADMIN cuenta pero no lleva tope diario")
    void adminSinTope() {
        Empresa admin = new Empresa();
        admin.setId(3L);
        admin.setPlanSaas("ADMIN");
        when(empresaRepository.findById(3L)).thenReturn(Optional.of(admin));

        assertThat(service.reservar(3L)).isEqualTo(OK);

        verify(rateLimiter, never()).tryAcquireEstricto(anyString(), anyInt(), anyInt());
        verify(aiUsoRepository).upsertIncrement(eq(3L), anyInt(), anyInt(), eq(1), eq(0), eq(0), eq(0L), eq(0L));
    }

    // ── H7 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("H7: cuota 0 = «tu plan no incluye consultas con Hot» (no «cuota agotada»)")
    void cuotaCeroMensajePropio() {
        conPlan(2L, "EMPRENDEDOR", 0);

        assertThat(service.reservar(2L)).isEqualTo(SIN_PLAN);
        assertThat(SIN_PLAN.mensajeUsuario()).startsWith("Tu plan no incluye consultas con Hot");
        assertThat(SIN_PLAN.mensajeUsuario()).doesNotContainIgnoringCase("agotad");
    }

    @Test
    @DisplayName("H7: cuota mensual gastada = mensaje de agotada, distinto al de plan sin consultas")
    void cuotaAgotadaMensajePropio() {
        conPlan(2L, "PYME", 80);
        when(aiUsoRepository.reservarSlot(eq(2L), anyInt(), anyInt(), eq(80))).thenReturn(Collections.emptyList());

        assertThat(service.reservar(2L)).isEqualTo(CUOTA_MENSUAL_AGOTADA);
        assertThat(CUOTA_MENSUAL_AGOTADA.mensajeUsuario()).contains("todas las consultas").doesNotContain("no incluye");
    }

    // ── H4 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("H4: devolverConsulta baja 1 en SQL atómico y avisa si no había nada que devolver")
    void devolverConsulta() {
        when(aiUsoRepository.liberarSlot(eq(1L), anyInt(), anyInt())).thenReturn(1, 0);

        assertThat(service.devolverConsulta(1L)).isTrue();
        assertThat(service.devolverConsulta(1L)).isFalse();
    }

    @Test
    @DisplayName("H4: ReservaConsultaIa devuelve una sola vez aunque se llame varias veces o desde varios hilos")
    void sinDobleDevolucion() throws Exception {
        AiQuotaService cuota = mock(AiQuotaService.class);
        AtomicInteger devueltas = new AtomicInteger();
        when(cuota.devolverConsulta(7L)).thenAnswer(inv -> { devueltas.incrementAndGet(); return true; });
        ReservaConsultaIa reserva = new ReservaConsultaIa(cuota, 7L);

        int hilos = 16;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        CountDownLatch salida = new CountDownLatch(1);
        CountDownLatch fin = new CountDownLatch(hilos);
        for (int i = 0; i < hilos; i++) {
            pool.execute(() -> {
                try { salida.await(); reserva.devolver(); } catch (InterruptedException ignorado) { Thread.currentThread().interrupt(); }
                finally { fin.countDown(); }
            });
        }
        salida.countDown();
        assertThat(fin.await(10, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();

        assertThat(devueltas.get()).isEqualTo(1);
        assertThat(reserva.devolver()).isFalse();
    }

    @Test
    @DisplayName("H4: una respuesta ya entregada no se puede devolver")
    void entregadaNoSeDevuelve() {
        AiQuotaService cuota = mock(AiQuotaService.class);
        ReservaConsultaIa reserva = new ReservaConsultaIa(cuota, 7L);

        reserva.marcarEntregada();

        assertThat(reserva.devolver()).isFalse();
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    @DisplayName("H4: si la devolución falla (BD), no tapa el error original de la IA")
    void devolverNoLanza() {
        AiQuotaService cuota = mock(AiQuotaService.class);
        when(cuota.devolverConsulta(7L)).thenThrow(new IllegalStateException("bd caída"));

        assertThat(new ReservaConsultaIa(cuota, 7L).devolver()).isFalse();
    }
}
