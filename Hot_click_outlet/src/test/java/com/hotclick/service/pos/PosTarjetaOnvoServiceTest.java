package com.hotclick.service.pos;

import com.hotclick.model.PosQrSesion;
import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("POS tarjeta por la página de pago de ONVO")
class PosTarjetaOnvoServiceTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 1, 1, 10, 0);

    private OnvoService onvo;
    private OnvoPaymentProvider provider;
    private PosQrSesionRepository repo;
    private PosTarjetaOnvoService svc;
    private PosQrSesion sesion;

    @BeforeEach
    void armar() {
        onvo = mock(OnvoService.class);
        provider = mock(OnvoPaymentProvider.class);
        repo = mock(PosQrSesionRepository.class);
        svc = new PosTarjetaOnvoService();
        svc.setOnvoParaTest(onvo);
        svc.setProviderParaTest(provider);
        svc.setRepoParaTest(repo);
        svc.setAppUrlParaTest("https://tienda.example/");
        svc.setClock(Clock.fixed(AHORA.atZone(Constants.ZONA_CR).toInstant(), Constants.ZONA_CR));
        when(onvo.isPagosDisponibles()).thenReturn(true);
        when(onvo.isMockMode()).thenReturn(false);
        when(onvo.modoEsperado()).thenReturn("test");
        sesion = PosQrMetodosTest.sesion("TARJETA", "TARJETA");
        sesion.setId(7L);
        sesion.setToken("tok");
        sesion.setTotal(5000);
        sesion.setFechaExpiracion(AHORA.plusMinutes(30));
        when(repo.findByTokenConEmpresa("tok")).thenReturn(Optional.of(sesion));
    }

    @Test
    @DisplayName("Crea el checkout por el total exacto y devuelve la URL de ONVO; el id queda con prefijo")
    void iniciaCreaCheckout() {
        when(onvo.crearCheckoutSession(eq(5000), anyString(), anyString(), anyString(), isNull(), anyMap()))
            .thenReturn(new OnvoService.OnvoCheckoutSession("cs_1", "https://pay.onvo.example/cs_1"));

        Map<String, Object> r = svc.iniciar("tok");

        assertThat(r).containsEntry("url", "https://pay.onvo.example/cs_1").containsEntry("monto", 5000).containsEntry("moneda", "CRC");
        assertThat(sesion.getStripeSessionId()).isEqualTo("ONVOCS:cs_1");
        verify(onvo).crearCheckoutSession(eq(5000), anyString(),
            eq("https://tienda.example/pos/pago/tok?resultado=exito"),
            eq("https://tienda.example/pos/pago/tok?resultado=cancelado"), isNull(), anyMap());
        verify(repo).save(sesion);
    }

    @Test
    @DisplayName("Sin ONVO, en modo simulado, sin tarjeta habilitada, vencida o ya cobrada: no crea nada")
    void failClosed() {
        when(onvo.isMockMode()).thenReturn(true);
        assertThatThrownBy(() -> svc.iniciar("tok")).hasMessage(PosTarjetaOnvoService.MSG_NO_DISPONIBLE);
        when(onvo.isMockMode()).thenReturn(false);

        sesion.setMetodosHabilitados("SINPE");
        assertThatThrownBy(() -> svc.iniciar("tok")).hasMessage("Este cobro no acepta tarjeta");
        sesion.setMetodosHabilitados("TARJETA");

        sesion.setFechaExpiracion(AHORA.minusMinutes(1));
        assertThatThrownBy(() -> svc.iniciar("tok")).isInstanceOf(java.util.NoSuchElementException.class);
        sesion.setFechaExpiracion(AHORA.plusMinutes(30));

        sesion.setEstado("PAGADO");
        assertThatThrownBy(() -> svc.iniciar("tok")).isInstanceOf(IllegalStateException.class);
        verify(onvo, never()).crearCheckoutSession(anyInt(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Con un SINPE abierto no se cambia a tarjeta")
    void conSinpeAbierto() {
        sesion.setStripeSessionId("ONVOPI:pi_1");
        assertThatThrownBy(() -> svc.iniciar("tok")).hasMessage(PosTarjetaOnvoService.MSG_ABIERTO_SINPE);
        verify(onvo, never()).crearCheckoutSession(anyInt(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Reintento: expira el checkout anterior antes de crear otro; si ONVO no lo confirma, no crea")
    void reintentoExpiraElAnterior() {
        sesion.setStripeSessionId("ONVOCS:cs_old");
        when(provider.expirarSesionParaCancelar("cs_old")).thenReturn(false);
        assertThatThrownBy(() -> svc.iniciar("tok")).hasMessage(PosTarjetaOnvoService.MSG_NO_CERRADA);
        verify(onvo, never()).crearCheckoutSession(anyInt(), any(), any(), any(), any(), any());

        when(provider.expirarSesionParaCancelar("cs_old")).thenReturn(true);
        when(onvo.crearCheckoutSession(eq(5000), anyString(), anyString(), anyString(), isNull(), anyMap()))
            .thenReturn(new OnvoService.OnvoCheckoutSession("cs_new", "https://pay.onvo.example/cs_new"));
        svc.iniciar("tok");
        assertThat(sesion.getStripeSessionId()).isEqualTo("ONVOCS:cs_new");
    }

    @Test
    @DisplayName("Si no se puede guardar el id, el checkout recién creado se expira")
    void falloAlGuardarExpiraElCheckout() {
        when(onvo.crearCheckoutSession(eq(5000), anyString(), anyString(), anyString(), isNull(), anyMap()))
            .thenReturn(new OnvoService.OnvoCheckoutSession("cs_1", "https://pay.onvo.example/cs_1"));
        when(repo.save(any())).thenThrow(new IllegalStateException("bd"));
        assertThatThrownBy(() -> svc.iniciar("tok")).isInstanceOf(IllegalStateException.class);
        verify(provider).expirarSesionParaCancelar("cs_1");
    }

    private void checkoutPagado(String modo, long monto, String estadoIntent) {
        sesion.setStripeSessionId("ONVOCS:cs_1");
        doReturn(Map.of(
            "id", "cs_1", "status", "complete", "paymentStatus", "paid", "mode", modo, "paymentIntentId", "pi_1"))
            .when(onvo).obtenerCheckoutSession("cs_1");
        doReturn(Map.of(
            "id", "pi_1", "status", estadoIntent, "mode", modo, "amount", monto, "currency", "CRC"))
            .when(onvo).obtenerPaymentIntent("pi_1");
    }

    @Test
    @DisplayName("Pagado solo con sesión paid, intent succeeded, mismo modo, monto y moneda exactos")
    void leePagado() {
        checkoutPagado("test", 500_000L, "succeeded");
        assertThat(svc.leer(sesion)).isEqualTo(PosTarjetaOnvoService.Lectura.PAGADO);
    }

    @Test
    @DisplayName("Monto distinto o modo distinto: nunca pagado")
    void leeDatosDistintos() {
        checkoutPagado("test", 400_000L, "succeeded");
        assertThat(svc.leer(sesion)).isEqualTo(PosTarjetaOnvoService.Lectura.DATOS_DISTINTOS);
        checkoutPagado("live", 500_000L, "succeeded");
        assertThat(svc.leer(sesion)).isEqualTo(PosTarjetaOnvoService.Lectura.DATOS_DISTINTOS);
    }

    @Test
    @DisplayName("Sin pagar o ONVO sin respuesta: esperar o no consultable")
    void leeEsperandoYFallo() {
        sesion.setStripeSessionId("ONVOCS:cs_1");
        doReturn(Map.of("id", "cs_1", "status", "open", "paymentStatus", "unpaid", "mode", "test"))
            .when(onvo).obtenerCheckoutSession("cs_1");
        assertThat(svc.leer(sesion)).isEqualTo(PosTarjetaOnvoService.Lectura.ESPERANDO);
        doThrow(new IllegalStateException("caído")).when(onvo).obtenerCheckoutSession("cs_1");
        assertThat(svc.leer(sesion)).isEqualTo(PosTarjetaOnvoService.Lectura.NO_CONSULTABLE);
    }

    @Test
    @DisplayName("Cerrar: true solo si ONVO confirma la expiración; sin checkout no hay nada que cerrar")
    void cerrar() {
        assertThat(svc.cerrar(sesion)).isTrue();
        sesion.setStripeSessionId("ONVOCS:cs_1");
        when(provider.expirarSesionParaCancelar("cs_1")).thenReturn(false);
        assertThat(svc.cerrar(sesion)).isFalse();
        doThrow(new IllegalStateException("x")).when(provider).expirarSesionParaCancelar("cs_1");
        assertThat(svc.cerrar(sesion)).isFalse();
        doReturn(true).when(provider).expirarSesionParaCancelar("cs_1");
        assertThat(svc.cerrar(sesion)).isTrue();
    }

    @Test
    @DisplayName("Disponible solo con ONVO real")
    void disponible() {
        assertThat(svc.disponible()).isTrue();
        when(onvo.isPagosDisponibles()).thenReturn(false);
        assertThat(svc.disponible()).isFalse();
    }
}
