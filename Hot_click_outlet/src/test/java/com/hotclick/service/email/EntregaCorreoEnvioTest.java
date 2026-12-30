package com.hotclick.service.email;

import com.hotclick.service.ResendEmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("EntregaCorreoEnvio — interruptores apagados, idempotencia, guardas y fallos que no rompen la entrega")
class EntregaCorreoEnvioTest {

    private static final String COMPRADOR = "sofia@ejemplo.test";
    private static final String NEGOCIO = "tienda@ejemplo.test";

    private final ResendEmailService resend = mock(ResendEmailService.class);
    private final NotificacionCorreoLogService correoLog = mock(NotificacionCorreoLogService.class);
    private final EntregaCorreoEnvio envio = new EntregaCorreoEnvio();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        EntregaEmailBuilder entrega = new EntregaEmailBuilder();
        LiberacionEmailBuilder liberacion = new LiberacionEmailBuilder();
        ReflectionTestUtils.setField(entrega, "layout", layout);
        ReflectionTestUtils.setField(liberacion, "layout", layout);
        ReflectionTestUtils.setField(envio, "resendEmailService", resend);
        ReflectionTestUtils.setField(envio, "entregaBuilder", entrega);
        ReflectionTestUtils.setField(envio, "liberacionBuilder", liberacion);
        ReflectionTestUtils.setField(envio, "correoLog", correoLog);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(true);
    }

    private void encender(boolean comprador, boolean negocio) {
        ReflectionTestUtils.setField(envio, "compradorHabilitado", comprador);
        ReflectionTestUtils.setField(envio, "negocioHabilitado", negocio);
    }

    private static EntregaCorreoDatos entrega(boolean envioPropio, String correo, boolean prueba) {
        return new EntregaCorreoDatos(31L, "HC-2040", "Sofía", correo, "b".repeat(64), "Tienda Luna", envioPropio, null, prueba);
    }

    private static LiberacionCorreoDatos liberacion(long monto, String correo, boolean prueba) {
        return new LiberacionCorreoDatos(31L, "HC-2040", "Tienda Luna", correo, monto, prueba);
    }

    @Test
    @DisplayName("Por defecto (propiedades sin definir) todo está apagado: no envía y no escribe el log")
    void apagadoPorDefecto() {
        assertThat(envio.compradorHabilitado()).isFalse();
        assertThat(envio.negocioHabilitado()).isFalse();

        envio.enviarEntregado(entrega(false, COMPRADOR, false));
        envio.enviarEntregado(entrega(true, COMPRADOR, false));
        assertThat(envio.enviarRecordatorio(entrega(true, COMPRADOR, false), 1)).isFalse();
        envio.enviarDineroLiberado(liberacion(1000, NEGOCIO, false));

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Envío normal o retiro: sale «fue entregado» con clave ENTREGADO")
    void entregadoNormal() {
        encender(true, false);

        envio.enviarEntregado(entrega(false, COMPRADOR, false));

        verify(correoLog).reclamar("ENTREGADO", "PEDIDO", 31L, "COMPRADOR");
        verify(resend).send(eq(COMPRADOR), eq("Tu pedido #HC-2040 fue entregado"), anyString());
    }

    @Test
    @DisplayName("Envío propio: sale «confirmá que lo recibiste» con clave CONFIRMAR_RECIBIDO, no el de entregado")
    void entregadoEnvioPropio() {
        encender(true, false);

        envio.enviarEntregado(entrega(true, COMPRADOR, false));

        verify(correoLog).reclamar("CONFIRMAR_RECIBIDO", "PEDIDO", 31L, "COMPRADOR");
        verify(correoLog, never()).reclamar(eq("ENTREGADO"), anyString(), any(), anyString());
        verify(resend).send(eq(COMPRADOR), eq("¿Recibiste tu pedido #HC-2040? Confirmalo"), anyString());
    }

    @Test
    @DisplayName("Idempotencia: el segundo evento del mismo pedido (ENTREGADO → COMPLETADO) no reenvía")
    void segundoEventoNoReenvia() {
        encender(true, false);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(true, false);

        envio.enviarEntregado(entrega(true, COMPRADOR, false));
        envio.enviarEntregado(entrega(true, COMPRADOR, false));

        verify(resend, times(1)).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Recordatorios: clave propia por número, solo 1 y 2, solo envío propio")
    void recordatorios() {
        encender(true, false);

        assertThat(envio.enviarRecordatorio(entrega(true, COMPRADOR, false), 1)).isTrue();
        assertThat(envio.enviarRecordatorio(entrega(true, COMPRADOR, false), 2)).isTrue();
        assertThat(envio.enviarRecordatorio(entrega(true, COMPRADOR, false), 3)).isFalse();
        assertThat(envio.enviarRecordatorio(entrega(true, COMPRADOR, false), 0)).isFalse();
        assertThat(envio.enviarRecordatorio(entrega(false, COMPRADOR, false), 1)).isFalse();

        verify(correoLog).reclamar("RECORDATORIO_RECIBIDO_1", "PEDIDO", 31L, "COMPRADOR");
        verify(correoLog).reclamar("RECORDATORIO_RECIBIDO_2", "PEDIDO", 31L, "COMPRADOR");
        verify(resend, times(2)).send(eq(COMPRADOR), eq("Te recordamos confirmar tu pedido #HC-2040"), anyString());
    }

    @Test
    @DisplayName("Recordatorio ya enviado (log ocupado): devuelve false y no reenvía")
    void recordatorioRepetido() {
        encender(true, false);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(false);

        assertThat(envio.enviarRecordatorio(entrega(true, COMPRADOR, false), 1)).isFalse();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("Pedido de prueba, correo vacío o .internal: no se envía ni se reserva al comprador")
    void guardasDelComprador() {
        encender(true, false);

        envio.enviarEntregado(entrega(false, COMPRADOR, true));
        envio.enviarEntregado(entrega(false, null, false));
        envio.enviarEntregado(entrega(false, "  ", false));
        envio.enviarEntregado(entrega(true, "mostrador@hotclick.internal", false));

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Dinero liberado: solo con el interruptor del negocio, con clave DINERO_LIBERADO y al correo de la empresa")
    void dineroLiberado() {
        encender(false, true);

        envio.enviarDineroLiberado(liberacion(18_350, NEGOCIO, false));
        envio.enviarEntregado(entrega(false, COMPRADOR, false)); // el del comprador sigue apagado

        verify(correoLog).reclamar("DINERO_LIBERADO", "PEDIDO", 31L, "NEGOCIO");
        verify(resend).send(eq(NEGOCIO), eq("El comprador confirmó el pedido #HC-2040: liberamos ₡18.350"), anyString());
        verify(resend, never()).send(eq(COMPRADOR), anyString(), anyString());
    }

    @Test
    @DisplayName("Dinero liberado: sin monto, de prueba o sin correo de empresa no sale nada")
    void guardasDelNegocio() {
        encender(false, true);

        envio.enviarDineroLiberado(liberacion(0, NEGOCIO, false));
        envio.enviarDineroLiberado(liberacion(1000, NEGOCIO, true));
        envio.enviarDineroLiberado(liberacion(1000, null, false));
        envio.enviarDineroLiberado(null);

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Si el proveedor de correo falla, se libera la reserva y el error no sale")
    void fallaElProveedor() {
        encender(true, true);
        doThrow(new IllegalStateException("proveedor caído")).when(resend).send(anyString(), anyString(), anyString());

        envio.enviarEntregado(entrega(true, COMPRADOR, false)); // no lanza
        envio.enviarDineroLiberado(liberacion(1000, NEGOCIO, false)); // no lanza

        verify(correoLog).liberar("CONFIRMAR_RECIBIDO", "PEDIDO", 31L, "COMPRADOR");
        verify(correoLog).liberar("DINERO_LIBERADO", "PEDIDO", 31L, "NEGOCIO");
    }

    @Test
    @DisplayName("Si el log falla, no se envía y el error no sale")
    void fallaElLog() {
        encender(true, false);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenThrow(new IllegalStateException("BD caída"));

        envio.enviarEntregado(entrega(false, COMPRADOR, false)); // no lanza

        verify(resend, never()).send(anyString(), anyString(), anyString());
        verify(correoLog, never()).liberar(anyString(), anyString(), any(), anyString());
    }
}
