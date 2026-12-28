package com.hotclick.service.pos;

import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@DisplayName("POS tarjeta ONVO: cierre de la venta")
class PosQrVentaTarjetaOnvoTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 1, 1, 10, 0);

    private PosTarjetaOnvoService tarjeta;
    private PosQrSesionRepository repo;
    private AuditoriaAdminRegistroService auditoria;
    private PosQrVentaService venta;
    private PosQrSesion sesion;

    @BeforeEach
    void armar() {
        tarjeta = mock(PosTarjetaOnvoService.class);
        repo = mock(PosQrSesionRepository.class);
        auditoria = mock(AuditoriaAdminRegistroService.class);
        PosQrVentaCompletionService completion = mock(PosQrVentaCompletionService.class);
        venta = spy(new PosQrVentaService());
        ReflectionTestUtils.setField(venta, "posQrRepo", repo);
        ReflectionTestUtils.setField(venta, "completionService", completion);
        ReflectionTestUtils.setField(venta, "auditoria", auditoria);
        venta.setTarjetaOnvoParaTest(tarjeta);
        // Reloj fijo en hora de Costa Rica: la prueba no depende de la zona de la máquina (CI corre en UTC).
        venta.setClock(Clock.fixed(AHORA.atZone(Constants.ZONA_CR).toInstant(), Constants.ZONA_CR));
        sesion = PosQrMetodosTest.sesion("TARJETA", "TARJETA");
        sesion.setId(7L);
        sesion.setFechaExpiracion(AHORA.plusMinutes(10));
        sesion.setStripeSessionId("ONVOCS:cs_1");
        when(repo.findByStripeSessionId("ONVOCS:cs_1")).thenReturn(Optional.of(sesion));
        when(repo.reclamarParaCompletar(any())).thenReturn(1);
    }

    @Test
    @DisplayName("Webhook con cobro verificado cierra la venta una vez")
    void pagadoCierraLaVenta() {
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.PAGADO);
        verify(venta).completarPasarela("ONVOCS:cs_1");
    }

    @Test
    @DisplayName("Sin cobro verificado o con datos distintos: no cierra nada")
    void noPagadoNoCierra() {
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.ESPERANDO);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.NO_PAGADO);
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.DATOS_DISTINTOS);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.DATOS_DISTINTOS);
        verify(venta, never()).completarPasarela(any());
    }

    @Test
    @DisplayName("M1: cobro sobre una sesión cancelada o vencida: no hay venta; reembolso pendiente + auditoría, sin cambiar el estado")
    void fueraDePlazoMarcaReembolso() {
        sesion.setEstado("CANCELADO");
        when(repo.marcarSoloReembolsoPendiente(7L)).thenReturn(1);
        when(tarjeta.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);

        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);

        verify(venta, never()).completarPasarela(any());
        verify(repo).marcarSoloReembolsoPendiente(7L);
        verify(auditoria).registrar(eq(PosQrVentaService.AUDIT_REEMBOLSO_PENDIENTE), eq("POS_QR_SESION"), eq(7L), eq(9L),
            contains("CANCELADO"));
        assertThat(sesion.getEstado()).isEqualTo("CANCELADO");
        assertThat(sesion.isReembolsoPendiente()).isTrue();
    }

    @Test
    @DisplayName("M1: el mismo cobro fuera de plazo repetido no vuelve a auditar (DUPLICADO)")
    void fueraDePlazoRepetido() {
        sesion.setEstado("CANCELADO");
        sesion.setReembolsoPendiente(true);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.DUPLICADO);
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("A1: checkout de caja pagado sin sesión ligada: alerta guardada en auditoría y bandera en la sesión")
    void checkoutSinSesionQuedaGuardado() {
        PosQrSesion pisada = PosQrMetodosTest.sesion("TARJETA", "TARJETA");
        pisada.setId(7L);
        when(repo.findByStripeSessionId("ONVOCS:cs_pisado")).thenReturn(Optional.empty());
        when(repo.findById(7L)).thenReturn(Optional.of(pisada));
        when(tarjeta.sesionPosDeCheckoutHuerfano("cs_pisado")).thenReturn(7L);
        when(repo.marcarSoloReembolsoPendiente(7L)).thenReturn(1);

        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_pisado", true))
            .isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);

        verify(repo).marcarSoloReembolsoPendiente(7L);
        verify(auditoria).registrar(eq(PosQrVentaService.AUDIT_REEMBOLSO_PENDIENTE), eq("POS_QR_SESION"), eq(7L), eq(9L), anyString());
        verify(venta, never()).completarPasarela(any());
    }

    @Test
    @DisplayName("A1: sin origen pos-qr en el cuerpo, o si ONVO no lo confirma pagado y de caja: NO_ES_POS, sin alerta")
    void checkoutAjenoSinAlerta() {
        when(repo.findByStripeSessionId("ONVOCS:cs_tienda")).thenReturn(Optional.empty());
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_tienda", false))
            .isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.NO_ES_POS);
        verify(tarjeta, never()).sesionPosDeCheckoutHuerfano(any());

        when(tarjeta.sesionPosDeCheckoutHuerfano("cs_tienda")).thenReturn(null);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_tienda", true))
            .isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.NO_ES_POS);
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("A1: metadata sin id de sesión válido: igual queda la alerta guardada, sin bandera")
    void checkoutSinIdDeSesion() {
        when(repo.findByStripeSessionId("ONVOCS:cs_raro")).thenReturn(Optional.empty());
        when(tarjeta.sesionPosDeCheckoutHuerfano("cs_raro")).thenReturn(-1L);
        assertThat(venta.confirmarTarjetaOnvoPorWebhook("cs_raro", true))
            .isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);
        verify(repo, never()).marcarSoloReembolsoPendiente(any());
        verify(auditoria).registrar(eq(PosQrVentaService.AUDIT_REEMBOLSO_PENDIENTE), eq("POS_QR_SESION"), isNull(), isNull(), anyString());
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
        sesion.setFechaExpiracion(AHORA.minusHours(1));
        when(tarjeta.leerParaSondeo(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.ESPERANDO);
        when(tarjeta.cerrar(sesion)).thenReturn(false);
        assertThat(venta.verificarTarjetaOnvo(sesion)).isEqualTo("PENDIENTE");
        when(tarjeta.cerrar(sesion)).thenReturn(true);
        assertThat(venta.verificarTarjetaOnvo(sesion)).isEqualTo("EXPIRADO");
    }

    @Test
    @DisplayName("M2: el sondeo usa la lectura con intervalo (no el GET directo del webhook)")
    void sondeoUsaLecturaConIntervalo() {
        when(tarjeta.leerParaSondeo(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);
        venta.verificarTarjetaOnvo(sesion);
        verify(tarjeta, never()).leer(any());
        verify(venta).completarPasarela("ONVOCS:cs_1");
    }

    @Test
    @DisplayName("Sondeo sin sesión: error claro, sin consultar ni cerrar en ONVO")
    void sondeoSinSesion() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> venta.verificarTarjetaOnvo(null))
            .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(tarjeta);
        verify(repo, never()).save(any());
    }
}
