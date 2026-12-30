package com.hotclick.service.email;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.service.email.CancelacionCorreoDatos.Quien;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("EscenariosCorreoAviso — copia los datos y envía solo después del commit")
class EscenariosCorreoAvisoTest {

    private final EscenariosCorreoEnvio envio = mock(EscenariosCorreoEnvio.class);
    private final EscenariosCorreoAviso aviso = new EscenariosCorreoAviso();
    private Pedido pedido;
    private Empresa empresa;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(aviso, "envio", envio);
        Usuario cliente = new Usuario();
        cliente.setNombre("Sofía Rojas");
        cliente.setCorreo("sofia@ejemplo.test");
        empresa = new Empresa();
        empresa.setId(9L);
        empresa.setNombreComercial("Tienda Luna");
        empresa.setCorreoEmpresa("tienda@ejemplo.test");
        pedido = new Pedido();
        pedido.setId(31L);
        pedido.setNumeroPedido("HC-2040");
        pedido.setUsuarioFinal(cliente);
        pedido.setEmpresa(empresa);
        pedido.setTokenSeguimiento("c".repeat(64));
        pedido.setTotalPedido(18_350);
    }

    @Test
    @DisplayName("Con los interruptores apagados no prepara nada y deja que salga el seguimiento genérico con nota")
    void apagadoNoHaceNada() {
        assertThat(aviso.pedidoCancelado(pedido, Quien.TIENDA, "nota", false)).isFalse();
        aviso.pruebaTerminada(empresa, LocalDate.of(2026, 12, 19), 8);
        aviso.suspendidoPorImpago(empresa, LocalDate.of(2026, 12, 19));
        aviso.verificacionFiscal(empresa, true, new BigDecimal("23"), new BigDecimal("10"), null, LocalDate.of(2026, 12, 19));

        verify(envio, never()).enviarCanceladoAlComprador(any());
        verify(envio, never()).enviarCanceladoAlNegocio(any());
        verify(envio, never()).enviarPlan(any());
        verify(envio, never()).enviarComision(any(), any());
    }

    @Test
    @DisplayName("Cancelación con ambos interruptores: copia los datos, avisa a los dos y se hace cargo de la nota")
    void cancelacionCopiaDatos() {
        when(envio.cancelacionCompradorHabilitado()).thenReturn(true);
        when(envio.cancelacionNegocioHabilitado()).thenReturn(true);

        assertThat(aviso.pedidoCancelado(pedido, Quien.HOTCLICK, "  Sin stock  ", true)).isTrue();

        ArgumentCaptor<CancelacionCorreoDatos> captor = ArgumentCaptor.forClass(CancelacionCorreoDatos.class);
        verify(envio).enviarCanceladoAlComprador(captor.capture());
        verify(envio).enviarCanceladoAlNegocio(any());
        CancelacionCorreoDatos d = captor.getValue();
        assertThat(d.pedidoId()).isEqualTo(31L);
        assertThat(d.nombreComprador()).isEqualTo("Sofía");
        assertThat(d.tienda()).isEqualTo("Tienda Luna");
        assertThat(d.monto()).isEqualTo(18_350);
        assertThat(d.canceladoPor()).isEqualTo(Quien.HOTCLICK);
        assertThat(d.motivo()).isEqualTo("Sin stock");
        assertThat(d.conCobro()).isTrue();
    }

    @Test
    @DisplayName("Cancelación solo con el interruptor del negocio: el comprador sigue con el seguimiento genérico")
    void cancelacionSoloNegocio() {
        when(envio.cancelacionNegocioHabilitado()).thenReturn(true);

        assertThat(aviso.pedidoCancelado(pedido, Quien.TIENDA, "nota", false)).isFalse();

        verify(envio).enviarCanceladoAlNegocio(any());
        verify(envio, never()).enviarCanceladoAlComprador(any());
    }

    @Test
    @DisplayName("Con transacción activa el envío espera al commit y no sale si se revierte")
    void esperaElCommit() {
        when(envio.planNegocioHabilitado()).thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            aviso.pruebaTerminada(empresa, LocalDate.of(2026, 12, 19), 8);
            verify(envio, never()).enviarPlan(any());

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) s.afterCommit();
            verify(envio).enviarPlan(any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("Verificación fiscal: sin cambio de comisión no se prepara el aviso; con cambio sí")
    void verificacionFiscal() {
        when(envio.comisionNegocioHabilitado()).thenReturn(true);
        LocalDate hoy = LocalDate.of(2026, 12, 19);

        aviso.verificacionFiscal(empresa, true, new BigDecimal("10.00"), new BigDecimal("10.00"), null, hoy);
        verify(envio, never()).enviarComision(any(), any());

        aviso.verificacionFiscal(empresa, true, new BigDecimal("23.00"), new BigDecimal("10.00"), null, hoy);
        verify(envio).enviarComision(any(), org.mockito.ArgumentMatchers.eq(hoy));
    }
}
