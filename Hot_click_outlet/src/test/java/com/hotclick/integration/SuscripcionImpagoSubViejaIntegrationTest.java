package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Suscripcion;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.SuscripcionRepository;
import com.hotclick.service.onvo.OnvoBillingClient;
import com.hotclick.service.suscripcion.SuscripcionOnvoChangeService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * S-054 (simulación C34, día 40): una tienda suspendida por impago paga con una suscripción ONVO nueva
 * ({@code POST /api/billing/impago/pagar}) y la vieja queda past_due en ONVO. Si ONVO después cobra la vieja, el negocio
 * pagaba dos veces y quedaban dos suscripciones activas cobrando cada mes. Con BD real (H2) y la forma real de las filas
 * que dejó la simulación: vieja VENCIDO con su id ONVO y nueva con otro id del mismo negocio.
 */
@DisplayName("S-054: pagar el impago cierra la suscripción ONVO vieja y no cobra dos veces")
class SuscripcionImpagoSubViejaIntegrationTest extends BaseIntegrationTest {

    private static final String VIEJA = "sub_s054_vieja";
    private static final String NUEVA = "sub_s054_nueva";

    @MockitoBean OnvoBillingClient onvoBilling;

    @Autowired SuscripcionOnvoChangeService service;
    @Autowired EmpresaRepository empresaRepository;
    @Autowired PlanRepository planRepository;
    @Autowired SuscripcionRepository suscripcionRepository;

    private Long empresaId;
    private Long viejaId;
    private Long nuevaId;
    private final LocalDate hoy = LocalDate.now(Constants.ZONA_CR);

    @BeforeEach
    void setUpImpago() {
        Plan plus = plan("NEGOCIO_PLUS");
        Plan emprendedor = plan("EMPRENDEDOR");
        Empresa e = new Empresa();
        e.setNombreEmpresa("s054-it");
        e.setNombreComercial("s054-it");
        e.setSlug("s054-it-1");
        e.setCorreoEmpresa("s054-it@test.cr");
        e.setEstadoEmpresa("SUSPENDIDO_IMPAGO");
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlanSaas("EMPRENDEDOR");
        e.setPlan(emprendedor);
        e.setEstadoPlan("VENCIDO");
        e.setFechaVencPlan(hoy.minusDays(3));
        e.setVisibilidadPublica(false);
        Empresa guardada = empresaRepository.saveAndFlush(e);
        empresaId = guardada.getId();

        // Forma real (simulación): la vieja de Negocio Plus vencida por impago y la nueva que creó el pago del impago.
        viejaId = fila(guardada, plus, "VENCIDO", VIEJA, hoy.minusDays(42), hoy.minusDays(12));
        nuevaId = fila(guardada, emprendedor, "TRIAL", NUEVA, hoy, null);

        when(onvoBilling.getPriceIdForPlan("NEGOCIO_PLUS")).thenReturn("price_plus");
    }

    @AfterEach
    void limpiarImpago() {
        jdbcTemplate.update("DELETE FROM hot_click_billing_ledger_tb");
        jdbcTemplate.update("DELETE FROM hot_click_suscripcion_tb");
        miembroEmpresaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("Paga la nueva: la vieja se cancela en ONVO y en local; un cobro posterior de la vieja no reactiva ni asienta")
    void pagarNuevaCancelaLaVieja() {
        LocalDate fin = hoy.plusDays(30);
        service.procesarPagoOnvoVerificado(NUEVA, "NEGOCIO_PLUS", fin, "in_s054_nueva", hoy);

        verify(onvoBilling).cancelarInmediato(VIEJA);
        verify(onvoBilling, never()).cancelarInmediato(NUEVA);
        assertThat(suscripcionRepository.findById(viejaId).orElseThrow().getEstado()).isEqualTo("CANCELADO");
        assertThat(suscripcionRepository.findById(nuevaId).orElseThrow().getEstado()).isEqualTo("ACTIVO");
        Empresa activa = empresaRepository.findById(empresaId).orElseThrow();
        assertThat(activa.getEstadoEmpresa()).isNotEqualTo("SUSPENDIDO_IMPAGO");
        assertThat(activa.getFechaVencPlan()).isEqualTo(fin);

        // ONVO reintenta la factura vieja y la cobra (lo que pasó en la simulación): no se aplica como otra mensualidad.
        service.procesarPagoOnvoVerificado(VIEJA, "NEGOCIO_PLUS", hoy.plusDays(60), "in_s054_vieja", hoy);

        Suscripcion vieja = suscripcionRepository.findById(viejaId).orElseThrow();
        assertThat(vieja.getEstado()).isEqualTo("CANCELADO");
        assertThat(vieja.getOnvoRevisionManualDesde()).as("queda para revisar la devolución").isNotNull();
        assertThat(empresaRepository.findById(empresaId).orElseThrow().getFechaVencPlan()).isEqualTo(fin);
        assertThat(cobrosOk()).as("un solo COBRO_OK en el ledger").isEqualTo(1);
    }

    @Test
    @DisplayName("Cobra primero la vieja: la nueva sin pagar se cancela en ONVO y ya no se puede cobrar encima")
    void cobraPrimeroLaViejaCancelaLaNueva() {
        LocalDate fin = hoy.plusDays(30);
        service.procesarPagoOnvoVerificado(VIEJA, "NEGOCIO_PLUS", fin, "in_s054_vieja", hoy);

        verify(onvoBilling).cancelarInmediato(NUEVA);
        assertThat(suscripcionRepository.findById(nuevaId).orElseThrow().getEstado()).isEqualTo("CANCELADO");
        assertThat(suscripcionRepository.findById(viejaId).orElseThrow().getEstado()).isEqualTo("ACTIVO");

        service.procesarPagoOnvoVerificado(NUEVA, "NEGOCIO_PLUS", hoy.plusDays(30), "in_s054_nueva", hoy);
        assertThat(cobrosOk()).isEqualTo(1);
        assertThat(suscripcionRepository.findById(nuevaId).orElseThrow().getEstado()).isEqualTo("CANCELADO");
    }

    @Test
    @DisplayName("ONVO no confirma la cancelación: la vieja queda CANCELADO, por cancelar y en revisión manual")
    void cancelacionFallidaQuedaEnRevision() {
        doThrow(new IllegalStateException("onvo caido")).when(onvoBilling).cancelarInmediato(anyString());

        service.procesarPagoOnvoVerificado(NUEVA, "NEGOCIO_PLUS", hoy.plusDays(30), "in_s054_nueva", hoy);

        Suscripcion vieja = suscripcionRepository.findById(viejaId).orElseThrow();
        assertThat(vieja.getEstado()).isEqualTo("CANCELADO");
        assertThat(vieja.getOnvoSubPorCancelar()).isEqualTo(VIEJA);
        assertThat(vieja.getOnvoRevisionManualDesde()).isNotNull();
        assertThat(suscripcionRepository.findById(nuevaId).orElseThrow().getEstado()).isEqualTo("ACTIVO");
    }

    private Integer cobrosOk() {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM hot_click_billing_ledger_tb WHERE fk_id_empresa = ? AND tipo = 'COBRO_OK'",
            Integer.class, empresaId);
    }

    private Plan plan(String nombre) {
        return planRepository.findByNombre(nombre).orElseGet(() -> {
            Plan p = new Plan();
            p.setNombre(nombre);
            return planRepository.saveAndFlush(p);
        });
    }

    private Long fila(Empresa e, Plan plan, String estado, String onvoId, LocalDate inicio, LocalDate fin) {
        Suscripcion s = new Suscripcion();
        s.setEmpresa(e);
        s.setPlan(plan);
        s.setEstado(estado);
        s.setOnvoSubscriptionId(onvoId);
        s.setOnvoCustomerId("cus_s054");
        s.setFechaInicio(inicio);
        s.setFechaFin(fin);
        return suscripcionRepository.saveAndFlush(s).getId();
    }
}
