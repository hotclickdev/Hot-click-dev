package com.hotclick.service.email;

import com.hotclick.service.ResendEmailService;
import com.hotclick.service.email.CancelacionCorreoDatos.Quien;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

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

@DisplayName("EscenariosCorreoEnvio — interruptores apagados, idempotencia, guardas y fallos que no rompen el flujo")
class EscenariosCorreoEnvioTest {

    private static final String COMPRADOR = "sofia@ejemplo.test";
    private static final String NEGOCIO = "tienda@ejemplo.test";
    private static final LocalDate DIA = LocalDate.of(2026, 12, 19);

    private final ResendEmailService resend = mock(ResendEmailService.class);
    private final NotificacionCorreoLogService correoLog = mock(NotificacionCorreoLogService.class);
    private final EscenariosCorreoEnvio envio = new EscenariosCorreoEnvio();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        CancelacionEmailBuilder cancelacion = new CancelacionEmailBuilder();
        FacturaEmailBuilder factura = new FacturaEmailBuilder();
        PlanEmailBuilder plan = new PlanEmailBuilder();
        ComisionEmailBuilder comision = new ComisionEmailBuilder();
        for (Object b : new Object[] {cancelacion, factura, plan, comision}) ReflectionTestUtils.setField(b, "layout", layout);
        ReflectionTestUtils.setField(envio, "resendEmailService", resend);
        ReflectionTestUtils.setField(envio, "cancelacionBuilder", cancelacion);
        ReflectionTestUtils.setField(envio, "facturaBuilder", factura);
        ReflectionTestUtils.setField(envio, "planBuilder", plan);
        ReflectionTestUtils.setField(envio, "comisionBuilder", comision);
        ReflectionTestUtils.setField(envio, "correoLog", correoLog);
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(true);
    }

    private void encenderTodo() {
        for (String f : new String[] {"cancelacionCompradorHabilitado", "cancelacionNegocioHabilitado", "facturaCompradorHabilitado",
            "planNegocioHabilitado", "comisionNegocioHabilitado"}) {
            ReflectionTestUtils.setField(envio, f, true);
        }
    }

    private static CancelacionCorreoDatos cancelacion(String correoComprador, String correoNegocio, boolean prueba) {
        return new CancelacionCorreoDatos(31L, "HC-2040", "Sofía", correoComprador, "c".repeat(64), "Tienda Luna", correoNegocio,
            1000, Quien.TIENDA, null, false, prueba);
    }

    private static FacturaCorreoDatos factura(String correo, boolean prueba) {
        return new FacturaCorreoDatos(7L, "HC-2040", "Sofía", correo, "d".repeat(64), "Tienda Luna", "factura electrónica",
            "001", 1000, LocalDateTime.of(2026, 12, 19, 10, 0), prueba);
    }

    private static PlanCorreoDatos plan(PlanCorreoDatos.Tipo tipo, String correo) {
        return new PlanCorreoDatos(9L, "Tienda Luna", correo, tipo, DIA, 8);
    }

    private static ComisionCorreoDatos comision(boolean aprobada, String antes, String despues, String correo) {
        return new ComisionCorreoDatos(9L, "Tienda Luna", correo, aprobada, new BigDecimal(antes), new BigDecimal(despues), null);
    }

    @Test
    @DisplayName("Por defecto (propiedades sin definir) todo está apagado: no envía y no escribe el log")
    void apagadoPorDefecto() {
        assertThat(envio.cancelacionCompradorHabilitado()).isFalse();
        assertThat(envio.cancelacionNegocioHabilitado()).isFalse();
        assertThat(envio.facturaCompradorHabilitado()).isFalse();
        assertThat(envio.planNegocioHabilitado()).isFalse();
        assertThat(envio.comisionNegocioHabilitado()).isFalse();

        envio.enviarCanceladoAlComprador(cancelacion(COMPRADOR, NEGOCIO, false));
        envio.enviarCanceladoAlNegocio(cancelacion(COMPRADOR, NEGOCIO, false));
        envio.enviarFacturaEmitida(factura(COMPRADOR, false));
        envio.enviarPlan(plan(PlanCorreoDatos.Tipo.PRUEBA_TERMINADA, NEGOCIO));
        envio.enviarComision(comision(true, "23", "10", NEGOCIO), DIA);

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Cancelación: comprador y negocio salen con su propio rol y la misma clave de pedido")
    void cancelacion() {
        encenderTodo();

        envio.enviarCanceladoAlComprador(cancelacion(COMPRADOR, NEGOCIO, false));
        envio.enviarCanceladoAlNegocio(cancelacion(COMPRADOR, NEGOCIO, false));

        verify(correoLog).reclamar("CANCELADO_TIENDA", "PEDIDO", 31L, "COMPRADOR");
        verify(correoLog).reclamar("CANCELADO_TIENDA", "PEDIDO", 31L, "NEGOCIO");
        verify(resend).send(eq(COMPRADOR), eq("Tienda Luna canceló tu pedido #HC-2040"), anyString());
        verify(resend).send(eq(NEGOCIO), eq("Cancelaste el pedido #HC-2040"), anyString());
    }

    @Test
    @DisplayName("Cancelación: el interruptor de cada destinatario es independiente")
    void cancelacionInterruptoresIndependientes() {
        ReflectionTestUtils.setField(envio, "cancelacionNegocioHabilitado", true);

        envio.enviarCanceladoAlComprador(cancelacion(COMPRADOR, NEGOCIO, false));
        envio.enviarCanceladoAlNegocio(cancelacion(COMPRADOR, NEGOCIO, false));

        verify(resend, times(1)).send(eq(NEGOCIO), anyString(), anyString());
        verify(resend, never()).send(eq(COMPRADOR), anyString(), anyString());
    }

    @Test
    @DisplayName("Idempotencia: el segundo evento del mismo recurso no reenvía")
    void segundoEventoNoReenvia() {
        encenderTodo();
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenReturn(true, false);

        envio.enviarFacturaEmitida(factura(COMPRADOR, false));
        envio.enviarFacturaEmitida(factura(COMPRADOR, false));

        verify(resend, times(1)).send(anyString(), anyString(), anyString());
        verify(correoLog, times(2)).reclamar("FACTURA_EMITIDA", "COMPROBANTE", 7L, "COMPRADOR");
    }

    @Test
    @DisplayName("Factura: sale al comprador con clave por comprobante")
    void factura() {
        encenderTodo();

        envio.enviarFacturaEmitida(factura(COMPRADOR, false));

        verify(resend).send(eq(COMPRADOR), eq("Ya emitimos tu factura electrónica del pedido #HC-2040"), anyString());
    }

    @Test
    @DisplayName("Plan: la prueba terminada se envía una vez por negocio; la suspensión lleva el día en la clave")
    void plan() {
        encenderTodo();

        envio.enviarPlan(plan(PlanCorreoDatos.Tipo.PRUEBA_TERMINADA, NEGOCIO));
        envio.enviarPlan(plan(PlanCorreoDatos.Tipo.SUSPENDIDO_IMPAGO, NEGOCIO));

        verify(correoLog).reclamar("PRUEBA_TERMINADA", "EMPRESA", 9L, "NEGOCIO");
        verify(correoLog).reclamar("SUSPENDIDO_IMPAGO_20261219", "EMPRESA", 9L, "NEGOCIO");
        verify(resend).send(eq(NEGOCIO), eq("Tu prueba gratis de HotClick terminó"), anyString());
        verify(resend).send(eq(NEGOCIO), eq("Tu tienda en HotClick está suspendida por falta de pago"), anyString());
    }

    @Test
    @DisplayName("Comisión: aprobada con cambio sale con el día en la clave; sin cambio no sale; rechazada sí")
    void comision() {
        encenderTodo();

        envio.enviarComision(comision(true, "10.00", "10.00", NEGOCIO), DIA);
        verifyNoInteractions(resend);

        envio.enviarComision(comision(true, "23.00", "10.00", NEGOCIO), DIA);
        envio.enviarComision(comision(false, "23.00", "23.00", NEGOCIO), DIA);

        verify(correoLog).reclamar("COMISION_APROBADA_20261219", "EMPRESA", 9L, "NEGOCIO");
        verify(correoLog).reclamar("COMISION_RECHAZADA_20261219", "EMPRESA", 9L, "NEGOCIO");
        verify(resend).send(eq(NEGOCIO), eq("Verificamos tu facturación: tu comisión baja a 10 %"), anyString());
        verify(resend).send(eq(NEGOCIO), eq("No pudimos verificar tu inscripción en Hacienda"), anyString());
    }

    @Test
    @DisplayName("Pedidos de prueba, correos vacíos o .internal y datos nulos: no se envía nada")
    void guardas() {
        encenderTodo();

        envio.enviarCanceladoAlComprador(cancelacion(COMPRADOR, NEGOCIO, true));
        envio.enviarCanceladoAlNegocio(cancelacion(COMPRADOR, NEGOCIO, true));
        envio.enviarFacturaEmitida(factura(COMPRADOR, true));
        envio.enviarCanceladoAlComprador(cancelacion(null, NEGOCIO, false));
        envio.enviarCanceladoAlComprador(cancelacion("  ", NEGOCIO, false));
        envio.enviarCanceladoAlComprador(cancelacion("x@demo.internal", NEGOCIO, false));
        envio.enviarCanceladoAlNegocio(cancelacion(COMPRADOR, null, false));
        envio.enviarFacturaEmitida(factura("", false));
        envio.enviarPlan(plan(PlanCorreoDatos.Tipo.PRUEBA_TERMINADA, "x@demo.internal"));
        envio.enviarComision(comision(false, "23", "23", null), DIA);
        envio.enviarCanceladoAlComprador(null);
        envio.enviarCanceladoAlNegocio(null);
        envio.enviarFacturaEmitida(null);
        envio.enviarPlan(null);
        envio.enviarComision(null, DIA);

        verifyNoInteractions(resend);
        verifyNoInteractions(correoLog);
    }

    @Test
    @DisplayName("Si el envío falla: no lanza, libera la reserva para reintentar y el log no lleva el correo en claro")
    void falloLiberaReserva() {
        encenderTodo();
        doThrow(new IllegalStateException("proveedor caído")).when(resend).send(anyString(), anyString(), anyString());

        envio.enviarCanceladoAlComprador(cancelacion(COMPRADOR, NEGOCIO, false));

        verify(correoLog).liberar("CANCELADO_TIENDA", "PEDIDO", 31L, "COMPRADOR");
    }

    @Test
    @DisplayName("Si falla el log: no lanza y no se envía")
    void falloDelLog() {
        encenderTodo();
        when(correoLog.reclamar(anyString(), anyString(), any(), anyString())).thenThrow(new IllegalStateException("bd caída"));

        envio.enviarPlan(plan(PlanCorreoDatos.Tipo.PRUEBA_TERMINADA, NEGOCIO));

        verifyNoInteractions(resend);
        verify(correoLog, never()).liberar(anyString(), anyString(), any(), anyString());
    }
}
