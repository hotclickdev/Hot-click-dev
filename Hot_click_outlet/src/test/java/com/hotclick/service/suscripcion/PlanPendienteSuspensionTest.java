package com.hotclick.service.suscripcion;

import com.hotclick.model.Plan;
import com.hotclick.model.Suscripcion;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.SuscripcionRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.onvo.OnvoBillingClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("S-021: el plan impago se relee por id (el de la suscripción es perezoso y puede no tener sesión)")
class PlanPendienteSuspensionTest {

    @Test
    @DisplayName("usa el plan completo del repositorio, no el de la suscripción")
    void releePlanPorId() {
        SuscripcionRepository subs = mock(SuscripcionRepository.class);
        PlanRepository planes = mock(PlanRepository.class);
        Plan perezoso = new Plan();
        perezoso.setId(10L); // solo el id, como un proxy sin inicializar
        Suscripcion sub = new Suscripcion();
        sub.setPlan(perezoso);
        when(subs.findTopByEmpresaIdAndEstadoOrderByFechaCreacionDesc(15L, "VENCIDO")).thenReturn(Optional.of(sub));
        Plan completo = new Plan();
        completo.setId(10L);
        completo.setNombre("NEGOCIO_PLUS");
        completo.setPrecioMensual(49);
        when(planes.findById(10L)).thenReturn(Optional.of(completo));
        SuscripcionOnvoChangeService svc = new SuscripcionOnvoChangeService(subs, mock(EmpresaRepository.class), planes,
            mock(OnvoBillingClient.class), mock(OnvoService.class), mock(SuscripcionPlanSupport.class), null);

        Optional<Plan> r = svc.planPendienteDeSuspension(15L);

        assertThat(r).containsSame(completo);
    }

    @Test
    @DisplayName("un plan gratis no es mensualidad pendiente")
    void planGratisNoCuenta() {
        SuscripcionRepository subs = mock(SuscripcionRepository.class);
        PlanRepository planes = mock(PlanRepository.class);
        Plan p = new Plan();
        p.setId(1L);
        Suscripcion sub = new Suscripcion();
        sub.setPlan(p);
        when(subs.findTopByEmpresaIdAndEstadoOrderByFechaCreacionDesc(15L, "VENCIDO")).thenReturn(Optional.of(sub));
        Plan gratis = new Plan();
        gratis.setId(1L);
        gratis.setPrecioMensual(0);
        when(planes.findById(1L)).thenReturn(Optional.of(gratis));
        SuscripcionOnvoChangeService svc = new SuscripcionOnvoChangeService(subs, mock(EmpresaRepository.class), planes,
            mock(OnvoBillingClient.class), mock(OnvoService.class), mock(SuscripcionPlanSupport.class), null);

        assertThat(svc.planPendienteDeSuspension(15L)).isEmpty();
    }
}
