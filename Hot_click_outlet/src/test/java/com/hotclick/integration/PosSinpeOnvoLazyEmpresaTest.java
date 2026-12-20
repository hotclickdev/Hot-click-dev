package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.pos.PosSinpeOnvoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * F2-09: {@code iniciar} no es transaccional y con open-in-view=false la empresa LAZY de la sesión
 * lanzaba LazyInitializationException (503 en producción). Sin transacción de test a propósito.
 */
@DisplayName("[POS] SINPE ONVO iniciar sin sesión abierta: empresa LAZY")
class PosSinpeOnvoLazyEmpresaTest extends BaseIntegrationTest {

    @Autowired private PosSinpeOnvoService servicio;
    @Autowired private PosQrSesionRepository sesionRepo;
    @Autowired private EmpresaRepository empresaRepository;
    @MockitoBean private OnvoService onvo;

    @AfterEach
    void limpiar() { sesionRepo.deleteAll(); }

    @Test
    @DisplayName("lee el estado de la empresa sin LazyInitializationException")
    void iniciaSinProxyLazy() {
        Empresa e = new Empresa();
        String slug = "sinpe-lazy-" + System.nanoTime();
        e.setNombreEmpresa("Lazy"); e.setSlug(slug); e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        e = empresaRepository.saveAndFlush(e);

        PosQrSesion s = new PosQrSesion();
        s.setToken("tok" + System.nanoTime());
        s.setEmpresa(e);
        s.setUsuario(usuarioRepository.saveAndFlush(crearUsuario("lazy-" + System.nanoTime() + "@test.cr", "Lazy",
            obtenerOCrearRol(Constants.ROL_ADMIN, 10))));
        s.setItemsJson("[{\"nombre\":\"X\",\"cantidad\":1}]");
        s.setTotal(5000);
        s.setMetodoPago("SINPE");
        s.setMetodosHabilitados("SINPE");
        s.setEstado("PENDIENTE");
        s.setFechaExpiracion(LocalDateTime.now(Constants.ZONA_CR).plusMinutes(30));
        s = sesionRepo.saveAndFlush(s);

        when(onvo.isPagosDisponibles()).thenReturn(true);
        when(onvo.isMockMode()).thenReturn(false);
        when(onvo.sinpeDestino()).thenReturn("DESTINO_PRUEBA");
        when(onvo.crearPaymentIntent(anyInt(), anyString(), anyMap())).thenReturn(new OnvoService.OnvoPaymentIntent("pi_lazy"));
        when(onvo.crearMetodoPagoSinpePos(any(), anyInt(), any(), any())).thenReturn(new OnvoService.OnvoPaymentMethod("pm_lazy"));

        Map<String, Object> r = servicio.iniciar(s.getToken(), "01-0000-0000", 0, "0000 0001");

        assertThat(r).containsEntry("destino", "DESTINO_PRUEBA").containsEntry("monto", 5000);
        assertThat(sesionRepo.findByToken(s.getToken()).orElseThrow().getStripeSessionId()).isEqualTo("ONVOPI:pi_lazy");
    }
}
