package com.hotclick.service.email;

import com.hotclick.service.ResendEmailService;
import com.hotclick.service.email.ReembolsoCorreoDatos.Medio;
import com.hotclick.service.email.ReembolsoCorreoDatos.Motivo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

@DisplayName("ReembolsoCorreoEnvio — interruptores apagados, idempotencia y fallos que no rompen el reembolso")
class ReembolsoCorreoEnvioTest {

    private final ResendEmailService resend = mock(ResendEmailService.class);
    private final NotificacionCorreoLogService correoLog = mock(NotificacionCorreoLogService.class);
    private final ReembolsoCorreoEnvio envio = new ReembolsoCorreoEnvio();

    @BeforeEach
    void setUp() {
        ReembolsoEmailBuilder builder = new ReembolsoEmailBuilder();
        ReflectionTestUtils.setField(builder, "layout", new EmailLayoutHelper());
        ReflectionTestUtils.setField(envio, "resendEmailService", resend);
        ReflectionTestUtils.setField(envio, "builder", builder);
        ReflectionTestUtils.setField(envio, "correoLog", correoLog);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(true);
    }

    private void encender(boolean comprador, boolean negocio) {
        ReflectionTestUtils.setField(envio, "compradorHabilitado", comprador);
        ReflectionTestUtils.setField(envio, "negocioHabilitado", negocio);
    }

    private static ReembolsoCorreoDatos datos(String correoComprador, boolean prueba) {
        return new ReembolsoCorreoDatos(70L, "HC-1052", "Andrea", correoComprador, "a".repeat(64),
            "Tienda Sol", "tienda@ejemplo.test", 15000, 15000, Medio.TARJETA, Motivo.CANCELACION, true, prueba);
    }

    @Test
    @DisplayName("Por defecto (propiedades sin definir) todo está apagado: no envía y no escribe el log")
    void apagadoPorDefecto() {
        assertThat(envio.habilitado()).isFalse();

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false));
        envio.enviarSinpeEnProceso(datos("andrea@ejemplo.test", false));

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Interruptor del comprador encendido y del negocio apagado: solo sale el del comprador")
    void soloComprador() {
        encender(true, false);

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false));

        verify(resend).send(eq("andrea@ejemplo.test"), eq("Te devolvimos ₡15.000 de tu pedido #HC-1052"), anyString());
        verify(resend, never()).send(eq("tienda@ejemplo.test"), anyString(), anyString());
        verify(correoLog).reclamar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "COMPRADOR");
        verify(correoLog, never()).reclamar(anyString(), anyString(), any(), eq("NEGOCIO"));
    }

    @Test
    @DisplayName("Interruptor del negocio encendido y del comprador apagado: solo sale el del negocio")
    void soloNegocio() {
        encender(false, true);

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false));

        verify(resend).send(eq("tienda@ejemplo.test"), eq("Se reembolsó el pedido #HC-1052 al comprador"), anyString());
        verify(resend, never()).send(eq("andrea@ejemplo.test"), anyString(), anyString());
    }

    @Test
    @DisplayName("Con los dos encendidos salen dos correos, cada uno con su clave de log")
    void losDos() {
        encender(true, true);

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false));

        verify(resend, times(2)).send(anyString(), anyString(), anyString());
        verify(correoLog).reclamar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "COMPRADOR");
        verify(correoLog).reclamar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "NEGOCIO");
    }

    @Test
    @DisplayName("Idempotencia: si el log ya tiene el envío (segundo evento del mismo pago), no reenvía")
    void segundoEventoNoReenvia() {
        encender(true, true);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(true, true, false, false);

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false)); // primer evento: comprador y negocio
        envio.enviarConfirmado(datos("andrea@ejemplo.test", false)); // segundo evento: ya reservado

        verify(resend, times(2)).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("SINPE en proceso usa otro tipo de log, de modo que el «confirmado» posterior sí sale")
    void sinpeEnProcesoTipoPropio() {
        encender(true, false);

        envio.enviarSinpeEnProceso(datos("andrea@ejemplo.test", false));

        verify(correoLog).reclamar("REEMBOLSO_SOLICITADO", "PAGO", 70L, "COMPRADOR");
        ArgumentCaptor<String> asunto = ArgumentCaptor.forClass(String.class);
        verify(resend).send(eq("andrea@ejemplo.test"), asunto.capture(), anyString());
        assertThat(asunto.getValue()).isEqualTo("Estamos gestionando tu reembolso del pedido #HC-1052");
    }

    @Test
    @DisplayName("Pedido de prueba, correo vacío o .internal: no se envía ni se reserva al comprador")
    void guardasDelComprador() {
        encender(true, false);

        envio.enviarConfirmado(datos("andrea@ejemplo.test", true));
        envio.enviarConfirmado(datos(null, false));
        envio.enviarConfirmado(datos("  ", false));
        envio.enviarConfirmado(datos("mostrador@hotclick.internal", false));

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Si el proveedor de correo falla, se libera la reserva y el error no sale (no rompe el reembolso)")
    void fallaElProveedor() {
        encender(true, false);
        doThrow(new IllegalStateException("SendGrid caído")).when(resend).send(anyString(), anyString(), anyString());

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false)); // no lanza

        verify(correoLog).liberar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "COMPRADOR");
    }

    @Test
    @DisplayName("Si el log falla, el error no sale y no se envía")
    void fallaElLog() {
        encender(true, false);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenThrow(new IllegalStateException("BD caída"));

        envio.enviarConfirmado(datos("andrea@ejemplo.test", false)); // no lanza

        verify(resend, never()).send(anyString(), anyString(), anyString());
        verify(correoLog, never()).liberar(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("Sin id de pago no hay clave de idempotencia: no se envía")
    void sinIdDePago() {
        encender(true, false);
        when(correoLog.reclamar(anyString(), anyString(), org.mockito.ArgumentMatchers.isNull(), anyString())).thenReturn(false);
        ReembolsoCorreoDatos d = new ReembolsoCorreoDatos(null, "HC-1", "A", "a@ejemplo.test", null,
            "T", "t@ejemplo.test", 1000, 1000, Medio.TARJETA, Motivo.OTRO, false, false);

        envio.enviarConfirmado(d);

        verify(resend, never()).send(anyString(), anyString(), anyString());
    }
}
