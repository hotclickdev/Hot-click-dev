package com.hotclick.service.fondo;

import com.hotclick.model.Empresa;
import com.hotclick.model.FondoBlancoUso;
import com.hotclick.model.Plan;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.FondoBlancoUsoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CupoFondoBlancoServiceTest {

    private FondoBlancoUsoRepository repo;
    private EmpresaRepository empresas;
    private CupoFondoBlancoService service;

    @BeforeEach
    void setUp() {
        repo = mock(FondoBlancoUsoRepository.class);
        empresas = mock(EmpresaRepository.class);
        Clock reloj = Clock.fixed(Instant.parse("2026-12-15T15:00:00Z"), ZoneOffset.UTC);
        service = new CupoFondoBlancoService(repo, empresas, reloj);
    }

    private void empresa(long id, String plan, String estadoPlan) {
        Empresa e = mock(Empresa.class);
        if (plan != null) {
            Plan p = new Plan();
            p.setNombre(plan);
            when(e.getPlan()).thenReturn(p);
        }
        when(e.getPlanSaas()).thenReturn("GRATUITO");
        when(e.getEstadoPlan()).thenReturn(estadoPlan);
        // Regresión LAZY: el plan se lee fuera de transacción, así que la empresa debe venir con JOIN FETCH del plan.
        when(empresas.findByIdWithPlan(id)).thenReturn(Optional.of(e));
    }

    @Test
    void planGratisTiene10YPlanesPagos100() {
        empresa(1L, "EMPRENDEDOR", "ACTIVO");
        empresa(2L, "PYME", "ACTIVO");
        empresa(3L, "NEGOCIO_PLUS", "ACTIVO");
        empresa(4L, null, "ACTIVO");
        assertThat(service.limite(1L)).isEqualTo(10);
        assertThat(service.limite(2L)).isEqualTo(100);
        assertThat(service.limite(3L)).isEqualTo(100);
        assertThat(service.limite(4L)).isEqualTo(10);
        assertThat(service.limite(99L)).isZero();
    }

    @Test
    void planPagoSinConfirmarCuentaComoGratis() {
        empresa(2L, "PYME", "REQUIERE_MEMBRESIA");
        assertThat(service.limite(2L)).isEqualTo(10);
    }

    @Test
    void losCuposSonConfigurables() {
        service.cupoGratis = 3;
        service.cupoPago = 7;
        service.planesPago = "emprendedor";
        empresa(1L, "EMPRENDEDOR", "ACTIVO");
        empresa(2L, "PYME", "ACTIVO");
        assertThat(service.limite(1L)).isEqualTo(7);
        assertThat(service.limite(2L)).isEqualTo(3);
    }

    @Test
    void reservarUsaElUpdateCondicionalConElTopeDelPlan() {
        empresa(2L, "PYME", "ACTIVO");
        when(repo.findByEmpresaIdAndAnioAndMes(2L, 2026, 12)).thenReturn(Optional.empty());
        when(repo.reservar(2L, 2026, 12, 100)).thenReturn(1);
        assertThat(service.reservar(2L)).isTrue();
        verify(repo).saveAndFlush(any(FondoBlancoUso.class));

        when(repo.reservar(2L, 2026, 12, 100)).thenReturn(0);
        assertThat(service.reservar(2L)).isFalse();
    }

    @Test
    void unaCarreraAlCrearLaFilaNoRompeLaReserva() {
        empresa(1L, "EMPRENDEDOR", "ACTIVO");
        when(repo.findByEmpresaIdAndAnioAndMes(1L, 2026, 12)).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));
        when(repo.reservar(1L, 2026, 12, 10)).thenReturn(1);
        assertThat(service.reservar(1L)).isTrue();
    }

    @Test
    void sinCupoNoTocaLaBase() {
        service.cupoGratis = 0;
        empresa(1L, "EMPRENDEDOR", "ACTIVO");
        assertThat(service.reservar(1L)).isFalse();
        verify(repo, never()).reservar(any(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void devolverUsaElMesDeLaReserva() {
        service.devolver(1L, LocalDate.of(2026, 11, 30));
        verify(repo).devolver(eq(1L), eq(2026), eq(11));
    }
}
