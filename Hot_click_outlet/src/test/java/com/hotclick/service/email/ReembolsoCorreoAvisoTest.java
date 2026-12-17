package com.hotclick.service.email;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.service.email.ReembolsoCorreoDatos.Medio;
import com.hotclick.service.email.ReembolsoCorreoDatos.Motivo;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("ReembolsoCorreoAviso — copia los datos y envía solo después del commit")
class ReembolsoCorreoAvisoTest {

    private final ReembolsoCorreoEnvio envio = mock(ReembolsoCorreoEnvio.class);
    private final ReembolsoCorreoAviso aviso = new ReembolsoCorreoAviso();
    private Pedido pedido;
    private Pago pago;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(aviso, "envio", envio);
        Usuario cliente = new Usuario();
        cliente.setNombre("Andrea Mora");
        cliente.setCorreo("andrea@ejemplo.test");
        Empresa empresa = new Empresa();
        empresa.setNombreComercial("Tienda Sol");
        empresa.setCorreoEmpresa("tienda@ejemplo.test");
        pedido = new Pedido();
        pedido.setNumeroPedido("HC-1052");
        pedido.setUsuarioFinal(cliente);
        pedido.setEmpresa(empresa);
        pedido.setTokenSeguimiento("b".repeat(64));
        pago = new Pago();
        pago.setId(70L);
        pago.setMonto(15000);
        pago.setMontoReembolsado(15000);
    }

    @Test
    @DisplayName("El motivo sale del estado previo del pedido")
    void motivoSegunEstado() {
        assertThat(ReembolsoCorreoAviso.motivoDe(Constants.PEDIDO_REVISION_SOBREVENTA)).isEqualTo(Motivo.SOBREVENTA);
        assertThat(ReembolsoCorreoAviso.motivoDe(Constants.PEDIDO_CANCELADO)).isEqualTo(Motivo.CANCELACION);
        assertThat(ReembolsoCorreoAviso.motivoDe(Constants.PEDIDO_PAGADO)).isEqualTo(Motivo.OTRO);
        assertThat(ReembolsoCorreoAviso.motivoDe(null)).isEqualTo(Motivo.OTRO);
    }

    @Test
    @DisplayName("Con los interruptores apagados no prepara nada ni toca los datos del pedido")
    void apagadoNoHaceNada() {
        when(envio.habilitado()).thenReturn(false);

        aviso.reembolsoCompletado(pedido, pago, false, Motivo.CANCELACION, true);
        aviso.sinpeEnGestion(pedido, pago, Motivo.OTRO);

        verify(envio, never()).enviarConfirmado(any());
        verify(envio, never()).enviarSinpeEnProceso(any());
    }

    @Test
    @DisplayName("Sin transacción activa envía en el acto con los datos copiados")
    void sinTransaccionEnvia() {
        when(envio.habilitado()).thenReturn(true);

        aviso.reembolsoCompletado(pedido, pago, true, Motivo.CANCELACION, true);

        ArgumentCaptor<ReembolsoCorreoDatos> captor = ArgumentCaptor.forClass(ReembolsoCorreoDatos.class);
        verify(envio).enviarConfirmado(captor.capture());
        ReembolsoCorreoDatos d = captor.getValue();
        assertThat(d.pagoId()).isEqualTo(70L);
        assertThat(d.numeroPedido()).isEqualTo("HC-1052");
        assertThat(d.nombreComprador()).isEqualTo("Andrea");
        assertThat(d.correoComprador()).isEqualTo("andrea@ejemplo.test");
        assertThat(d.tienda()).isEqualTo("Tienda Sol");
        assertThat(d.correoNegocio()).isEqualTo("tienda@ejemplo.test");
        assertThat(d.montoReembolsado()).isEqualTo(15000);
        assertThat(d.medio()).isEqualTo(Medio.SINPE);
        assertThat(d.motivo()).isEqualTo(Motivo.CANCELACION);
        assertThat(d.ventaRevertida()).isTrue();
        assertThat(d.esParcial()).isFalse();
    }

    @Test
    @DisplayName("Dentro de una transacción el correo espera al commit: si se revierte, no sale")
    void esperaAlCommit() {
        when(envio.habilitado()).thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            aviso.reembolsoCompletado(pedido, pago, false, Motivo.OTRO, false);
            verify(envio, never()).enviarConfirmado(any());

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCommit();
            }
            verify(envio).enviarConfirmado(any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("Datos incompletos (sin comprador ni monto) no rompen el aviso")
    void falloAlPrepararNoRompe() {
        when(envio.habilitado()).thenReturn(true);
        pago.setMonto(null);
        pedido.setUsuarioFinal(null);

        aviso.sinpeEnGestion(pedido, pago, Motivo.OTRO); // no lanza
    }

    @Test
    @DisplayName("Un fallo del envío después del commit tampoco sale")
    void falloPostCommitNoRompe() {
        when(envio.habilitado()).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("cola llena")).when(envio).enviarConfirmado(any());
        TransactionSynchronizationManager.initSynchronization();
        try {
            aviso.reembolsoCompletado(pedido, pago, false, Motivo.OTRO, false);
            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCommit(); // no lanza
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
