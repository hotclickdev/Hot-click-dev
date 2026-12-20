package com.hotclick.service.pos;

import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PosQrSesionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("POS tarjeta ONVO: cierre de la venta")
class PosQrVentaTarjetaOnvoTest {

    private PosTarjetaOnvoService tarjeta;
    private PosQrSesionRepository repo;
    private PosQrVentaService venta;
    private PosQrSesion sesion;

    @BeforeEach
    void armar() {
        tarjeta = mock(PosTarjetaOnvoService.class);
        repo = mock(PosQrSesionRepository.class);
        PosQrVentaCompletionService completion = mock(PosQrVentaCompletionService.class);
        venta = spy(new PosQrVentaService());
        ReflectionTestUtils.setField(venta, "posQrRepo", repo);
        ReflectionTestUtils.setField(venta, "completionService", completion);
        venta.setTarjetaOnvoParaTest(tarjeta);
        sesion = PosQrMetodosTest.sesion("TARJETA", "TARJETA");
        sesion.setStripeSessionId("ONVOCS:cs_1");
        when(repo.findByStripeSessionId("ONVOCS:cs_1")).thenReturn(Optional.of(sesion));
        when(repo.reclamarParaCompletar(any())).thenReturn(1);
    }

    @Test
    @DisplayName("Webhook con cobro verificado cierra la venta una vez")
    void pagadoCierraLaVenta() {
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.PAGADO);
        verify(venta).completarSiPagoPasarela("ONVOCS:cs_1");
    }

    @Test
    @DisplayName("Sin cobro verificado o con datos distintos: no cierra nada")
    void noPagadoNoCierra() {
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.ESPERANDO);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.NO_PAGADO);
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.DATOS_DISTINTOS);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.DATOS_DISTINTOS);
        verify(venta, never()).completarSiPagoPasarela(any());
    }

    @Test
    @DisplayName("Cobro sobre una sesión ya cancelada o vencida: no hay venta; se reporta para devolver el dinero")
    void fueraDePlazo() {
        sesion.setEstado("CANCELADO");
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);
        verify(venta, never()).completarSiPagoPasarela(any());
    }

    @Test
    @DisplayName("Evento repetido o sesión de otro tipo")
    void duplicadoYAjena() {
        sesion.setEstado("PAGADO");
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.DUPLICADO);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_otro")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.NO_ES_POS);
    }

    @Test
    @DisplayName("Sondeo: vencida y ONVO confirma el checkout expirado, la sesión pasa a EXPIRADO; si no, sigue pendiente")
    void sondeoVencida() {
        sesion.setFechaExpiracion(java.time.LocalDateTime.now().minusHours(1));
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.ESPERANDO);
        when(tarjeta.cerrar(sesion)).thenReturn(false);
        assertThat(venta.verificarTarjetaOnvo(sesion)).isEqualTo("PENDIENTE");
        when(tarjeta.cerrar(sesion)).thenReturn(true);
        assertThat(venta.verificarTarjetaOnvo(sesion)).isEqualTo("EXPIRADO");
    }
}
