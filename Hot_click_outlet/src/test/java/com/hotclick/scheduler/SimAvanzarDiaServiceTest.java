package com.hotclick.scheduler;

import com.hotclick.model.PayoutRequest;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.EncargoService;
import com.hotclick.service.InventoryForecastService;
import com.hotclick.service.SuscripcionService;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioCalculo;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioGeneracionService;
import com.hotclick.service.payment.ReservaTiendaVencidaService;
import com.hotclick.service.suscripcion.RenovacionesSuscripcionService;
import com.hotclick.service.suscripcion.TrialEmprendedorService;
import com.hotclick.service.wallet.WalletLiquidacionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Profiles;
import org.springframework.mock.env.MockEnvironment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SimAvanzarDiaService — reloj de la simulación local")
class SimAvanzarDiaServiceTest {

    private static final LocalDate HOY_DATOS = LocalDate.of(2026, 12, 13);

    @Mock FacturaNegocioGeneracionService facturaNegocio;
    @Mock RenovacionesSuscripcionService renovaciones;
    @Mock SuscripcionService suscripciones;
    @Mock TrialEmprendedorService trialEmprendedor;
    @Mock ReservaTiendaVencidaService reservasTienda;
    @Mock WalletLiquidacionService liquidacion;
    @Mock LiquidacionWalletScheduler liquidacionScheduler;
    @Mock EmpresaRepository empresas;
    @Mock InventoryForecastService pronostico;
    @Mock EncargoService encargos;

    SimAvanzarDiaService service;

    @BeforeEach
    void setUp() {
        service = new SimAvanzarDiaService(facturaNegocio, renovaciones, suscripciones, trialEmprendedor,
            reservasTienda, liquidacion, liquidacionScheduler, empresas, pronostico, encargos);
        when(facturaNegocio.generar(any())).thenReturn(Map.of("creadas", 0));
        when(empresas.findIdsByEstadoAfterCursor(eq("ACTIVO"), anyLong(), any())).thenReturn(List.of());
        when(trialEmprendedor.idsTrialVencidos(any())).thenReturn(List.of());
        when(liquidacion.empresasConVentasSinLiquidar(any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("corre los jobs en el orden del cron real (factura 00:20 → encargos 02:30 → billing 03:00 → trial 03:30 → liquidación 06:30)")
    void ordenDeLosJobs() {
        service.avanzarDia(LocalDate.of(2027, 1, 1), HOY_DATOS);

        InOrder orden = inOrder(facturaNegocio, encargos, renovaciones, suscripciones, trialEmprendedor, reservasTienda,
            liquidacion, empresas);
        orden.verify(facturaNegocio).generar(any());
        orden.verify(facturaNegocio).vencer(HOY_DATOS);
        orden.verify(encargos).marcarVencidos();
        orden.verify(renovaciones).generarRenovaciones(HOY_DATOS);
        orden.verify(suscripciones).expirarTrialsVencidos();
        orden.verify(suscripciones).expirarPastDueVencidos();
        orden.verify(suscripciones).cerrarCancelacionesVencidas();
        orden.verify(trialEmprendedor).idsTrialVencidos(HOY_DATOS);
        orden.verify(reservasTienda).ejecutar(any(LocalDateTime.class));
        orden.verify(liquidacion).empresasConVentasSinLiquidar(HOY_DATOS.atStartOfDay());
        orden.verify(empresas).findIdsByEstadoAfterCursor(eq("ACTIVO"), anyLong(), any());
    }

    @Test
    @DisplayName("el corte de tarjeta lo decide la fecha simulada; el corte de ventas, el día de los datos")
    void corteDeTarjetaConFechaSimulada() {
        LocalDateTime corte = HOY_DATOS.atStartOfDay();
        when(liquidacion.empresasConVentasSinLiquidar(corte)).thenReturn(List.of(7L));
        when(liquidacionScheduler.esDiaDeCorteTarjeta(7L, 16)).thenReturn(true);
        when(liquidacion.liquidar(eq(7L), any(), eq(corte))).thenReturn(Optional.of(new PayoutRequest()));

        Map<String, Object> r = service.avanzarDia(LocalDate.of(2027, 1, 16), HOY_DATOS);

        verify(liquidacion).liquidar(7L, PayoutRequest.LIQ_CONTRA_ENTREGA, corte);
        verify(liquidacion).liquidar(7L, PayoutRequest.LIQ_TARJETA, corte);
        @SuppressWarnings("unchecked")
        Map<String, Integer> liq = (Map<String, Integer>) ((Map<String, Object>) r.get("pasos")).get("liquidacion");
        assertThat(liq).containsEntry(PayoutRequest.LIQ_TARJETA, 1).containsEntry(PayoutRequest.LIQ_CONTRA_ENTREGA, 1);
    }

    @Test
    @DisplayName("fuera del día de corte solo liquida contra entrega")
    void sinCorteDeTarjeta() {
        when(liquidacion.empresasConVentasSinLiquidar(any())).thenReturn(List.of(7L));
        when(liquidacionScheduler.esDiaDeCorteTarjeta(7L, 5)).thenReturn(false);
        when(liquidacion.liquidar(anyLong(), any(), any())).thenReturn(Optional.empty());

        service.avanzarDia(LocalDate.of(2027, 1, 5), HOY_DATOS);

        verify(liquidacion).liquidar(eq(7L), eq(PayoutRequest.LIQ_CONTRA_ENTREGA), any());
        verify(liquidacion, never()).liquidar(eq(7L), eq(PayoutRequest.LIQ_TARJETA), any());
    }

    @Test
    @DisplayName("factura del negocio el día de corte: quincena cerrada del calendario simulado, llevada al día de los datos")
    void facturaNegocioEnDiaDeCorte() {
        // 2027-01-01 simulado con datos en 2026-12-13 (desfase 19 días): la quincena 16-31 dic queda en 27 nov - 12 dic
        service.avanzarDia(LocalDate.of(2027, 1, 1), HOY_DATOS);

        verify(facturaNegocio).generar(new FacturaNegocioCalculo.Periodo(
            LocalDate.of(2026, 11, 27), LocalDate.of(2026, 12, 12)));
        verify(facturaNegocio).vencer(HOY_DATOS);
    }

    @Test
    @DisplayName("sin envejecer (hoyDatos = fecha) el 16 factura del 1 al 15")
    void facturaNegocioSinDesfase() {
        LocalDate dia = LocalDate.of(2027, 1, 16);
        service.avanzarDia(dia, dia);

        verify(facturaNegocio).generar(new FacturaNegocioCalculo.Periodo(
            LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 15)));
    }

    @Test
    @DisplayName("regresión: fuera del 1 y el 16 no genera facturas (antes salía una por día con la base envejecida)")
    void facturaNegocioSoloEnDiaDeCorte() {
        Map<String, Object> r = service.avanzarDia(LocalDate.of(2027, 1, 5), HOY_DATOS);

        verify(facturaNegocio, never()).generar(any());
        verify(facturaNegocio).vencer(HOY_DATOS);
        @SuppressWarnings("unchecked")
        Map<String, Object> f = (Map<String, Object>) ((Map<String, Object>) r.get("pasos")).get("facturaNegocio");
        assertThat(f).containsKeys("omitida", "vencidas");
    }

    @Test
    @DisplayName("regresión S-017: vence los encargos aprobados sin pagar cada día simulado y devuelve cuántos")
    void venceEncargosAprobadosSinPagar() {
        when(encargos.marcarVencidos()).thenReturn(1);

        Map<String, Object> r = service.avanzarDia(LocalDate.of(2027, 3, 2), HOY_DATOS);

        verify(encargos).marcarVencidos();
        @SuppressWarnings("unchecked")
        Map<String, Object> pasos = (Map<String, Object>) r.get("pasos");
        assertThat(pasos).containsEntry("encargosVencidos", 1);
    }

    @Test
    @DisplayName("un paso que falla queda en el resultado y los siguientes corren igual")
    void pasoQueFallaNoDetieneLosDemas() {
        when(renovaciones.generarRenovaciones(any())).thenThrow(new IllegalStateException("x"));

        Map<String, Object> r = service.avanzarDia(LocalDate.of(2027, 1, 2), HOY_DATOS);

        @SuppressWarnings("unchecked")
        Map<String, Object> pasos = (Map<String, Object>) r.get("pasos");
        assertThat(pasos.get("renovaciones")).isEqualTo(Map.of("error", "IllegalStateException"));
        verify(suscripciones).expirarTrialsVencidos();
        verify(liquidacion).empresasConVentasSinLiquidar(any());
        assertThat(pasos).containsKeys("facturaNegocio", "trialEmprendedor", "reservasTiendaVencidas", "liquidacion",
            "abcPronostico");
    }

    @Test
    @DisplayName("no llama a los métodos con ShedLock (se saltarían con lockAtLeastFor)")
    void noUsaLosMetodosConCandado() {
        when(liquidacion.empresasConVentasSinLiquidar(any())).thenReturn(List.of(7L));
        when(liquidacion.liquidar(anyLong(), any(), any())).thenReturn(Optional.empty());

        service.avanzarDia(LocalDate.of(2027, 1, 2), HOY_DATOS);

        verify(liquidacionScheduler, never()).ejecutar();
        verify(liquidacionScheduler, never()).ejecutarPara(any());
        verify(liquidacionScheduler).esDiaDeCorteTarjeta(7L, 2);
        verify(reservasTienda, never()).programado();
    }

    @Test
    @DisplayName("el bean solo existe con sim + dev|test y nunca con perfil productivo")
    void perfilSoloSimulacion() {
        String expr = SimAvanzarDiaService.class.getAnnotation(Profile.class).value()[0];
        assertThat(acepta(expr, "sim", "dev")).isTrue();
        assertThat(acepta(expr, "sim", "test")).isTrue();
        assertThat(acepta(expr, "dev")).isFalse();
        assertThat(acepta(expr, "sim")).isFalse();
        assertThat(acepta(expr, "sim", "dev", "prod")).isFalse();
        assertThat(acepta(expr, "sim", "dev", "production")).isFalse();
        assertThat(acepta(expr, "sim", "dev", "staging")).isFalse();
    }

    static boolean acepta(String expr, String... perfiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles);
        return env.acceptsProfiles(Profiles.of(expr));
    }
}
