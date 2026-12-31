package com.hotclick.service.pos;

import com.hotclick.controller.PosQrController;
import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.PosQrService;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.service.email.NotificacionCorreoLogService;
import com.hotclick.service.pos.PosQrReciboCorreo.Resultado;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("QR de caja: recibo por correo")
class PosQrReciboCorreoTest {

    private static final String CORREO = "compra@cliente.example";

    @Mock PosQrSessionService sesiones;
    @Mock PosQrSesionRepository repo;
    @Mock ResendEmailService correo;
    @Mock NotificacionCorreoLogService correoLog;
    private PosQrReciboCorreo recibo;

    @BeforeEach
    void armar() {
        recibo = nuevo(true);
    }

    private PosQrReciboCorreo nuevo(boolean habilitado) {
        return new PosQrReciboCorreo(sesiones, repo, correo, new EmailLayoutHelper(), correoLog, habilitado);
    }

    private void cobroPagado(int impuesto, boolean primeraVez) {
        PosQrSesion s = PosQrMetodosTest.sesion("SINPE", null);
        s.setId(12L);
        s.setMontoImpuesto(impuesto);
        s.setFechaPago(LocalDateTime.now(Constants.ZONA_CR).minusHours(23));
        Map<String, Object> c = new HashMap<>();
        c.put("numeroCobro", "P-12");
        c.put("empresaNombre", "Bruma <b>Café</b>");
        c.put("metodoPago", "SINPE");
        c.put("total", 11300);
        c.put("fechaPago", "2026-10-02T15:30:12.5");
        c.put("referencia", "3F9A2C1B");
        c.put("items", List.of(Map.of("nombre", "Taza <script>", "cantidad", 2, "precioUnitario", 5000)));
        when(sesiones.getComprobante("tok")).thenReturn(c);
        when(repo.findByToken("tok")).thenReturn(Optional.of(s));
        when(correoLog.reclamar(PosQrReciboCorreo.TIPO, PosQrReciboCorreo.REFERENCIA, 12L, "COMPRADOR")).thenReturn(primeraVez);
    }

    @Test
    @DisplayName("Cobro pagado: manda el detalle al correo escrito, con los textos escapados y el IVA aparte")
    void envia() {
        cobroPagado(1300, true);
        assertThat(recibo.enviar("tok", " " + CORREO + " ")).isEqualTo(Resultado.ENVIADO);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(correo).send(eq(CORREO), eq("Recibo de tu pago #P-12"), html.capture());
        EmailLayoutHelper layout = new EmailLayoutHelper();
        assertThat(html.getValue())
            .contains("2 × Taza &lt;script&gt;", "Bruma &lt;b&gt;Café", "02/10/2026 15:30", "3F9A2C1B", ">IVA<")
            .contains(layout.monto(10000), layout.monto(1300), layout.monto(11300))
            .doesNotContain("<script>");
    }

    @Test
    @DisplayName("El mismo cobro no manda dos recibos")
    void unaSolaVez() {
        cobroPagado(0, false);
        assertThat(recibo.enviar("tok", CORREO)).isEqualTo(Resultado.YA_ENVIADO);
        verifyNoInteractions(correo);
    }

    @Test
    @DisplayName("Si el proveedor falla se libera la reserva y se puede reintentar")
    void falloPermiteReintento() {
        cobroPagado(0, true);
        doThrow(new IllegalStateException("caído")).when(correo).send(anyString(), anyString(), anyString());
        assertThat(recibo.enviar("tok", CORREO)).isEqualTo(Resultado.FALLO);
        verify(correoLog).liberar(PosQrReciboCorreo.TIPO, PosQrReciboCorreo.REFERENCIA, 12L, "COMPRADOR");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sin-arroba", "a@b", "a@b.cr,otro@b.cr", "a@b.cr\nBcc:x@y.cr", "<a>@b.cr"})
    @DisplayName("Correo inválido: no consulta el cobro ni envía")
    void correoInvalido(String malo) {
        assertThatThrownBy(() -> recibo.enviar("tok", malo)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(sesiones, correo, correoLog);
    }

    @Test
    @DisplayName("Apagado: no existe")
    void apagado() {
        assertThatThrownBy(() -> nuevo(false).enviar("tok", CORREO)).isInstanceOf(NoSuchElementException.class);
        verifyNoInteractions(sesiones, correo, correoLog);
    }

    @Test
    @DisplayName("Sin pagar no reserva ni envía")
    void sinPagar() {
        when(sesiones.getComprobante("tok")).thenThrow(new IllegalStateException("pendiente"));
        assertThatThrownBy(() -> recibo.enviar("tok", CORREO)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(correo, correoLog);
    }

    @Test
    @DisplayName("Pasadas 24 horas del pago ya no reserva ni envía")
    void vencido() {
        PosQrSesion s = PosQrMetodosTest.sesion("SINPE", null);
        s.setId(12L);
        s.setFechaPago(LocalDateTime.now(Constants.ZONA_CR).minusHours(25));
        when(sesiones.getComprobante("tok")).thenReturn(Map.of("numeroCobro", "P-12"));
        when(repo.findByToken("tok")).thenReturn(Optional.of(s));
        assertThat(recibo.enviar("tok", CORREO)).isEqualTo(Resultado.VENCIDO);
        verifyNoInteractions(correo, correoLog);
    }

    @Test
    @DisplayName("El controlador traduce cada resultado a su código HTTP")
    void codigosHttp() {
        PosQrService servicio = org.mockito.Mockito.mock(PosQrService.class);
        PosQrController controller = new PosQrController();
        ReflectionTestUtils.setField(controller, "posQrService", servicio);
        when(servicio.enviarRecibo(any(), any()))
            .thenReturn(Resultado.ENVIADO, Resultado.YA_ENVIADO, Resultado.VENCIDO, Resultado.FALLO)
            .thenThrow(new IllegalArgumentException("x"), new IllegalStateException("x"), new NoSuchElementException("x"));
        for (int esperado : new int[] {200, 409, 409, 503, 400, 409, 404}) {
            assertThat(controller.enviarRecibo("tok", new PosQrController.ReciboRequest(CORREO)).getStatusCode().value())
                .isEqualTo(esperado);
        }
    }
}
