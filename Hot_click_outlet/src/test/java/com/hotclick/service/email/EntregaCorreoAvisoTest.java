package com.hotclick.service.email;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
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

@DisplayName("EntregaCorreoAviso — copia los datos y envía solo después del commit")
class EntregaCorreoAvisoTest {

    private final EntregaCorreoEnvio envio = mock(EntregaCorreoEnvio.class);
    private final EntregaCorreoAviso aviso = new EntregaCorreoAviso();
    private Pedido pedido;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(aviso, "envio", envio);
        Usuario cliente = new Usuario();
        cliente.setNombre("Sofía Rojas");
        cliente.setCorreo("sofia@ejemplo.test");
        Empresa empresa = new Empresa();
        empresa.setNombreComercial("Tienda Luna");
        empresa.setCorreoEmpresa("tienda@ejemplo.test");
        pedido = new Pedido();
        pedido.setId(31L);
        pedido.setNumeroPedido("HC-2040");
        pedido.setUsuarioFinal(cliente);
        pedido.setEmpresa(empresa);
        pedido.setTokenSeguimiento("b".repeat(64));
        pedido.setMetodoEnvio(Constants.ENVIO_PROPIO_NEGOCIO);
        pedido.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
    }

    @Test
    @DisplayName("Con los interruptores apagados no prepara nada y deja que salga el seguimiento genérico con nota")
    void apagadoNoHaceNada() {
        assertThat(aviso.pedidoEntregado(pedido, "nota")).isFalse();
        aviso.dineroLiberado(pedido, 5000);

        verify(envio, never()).enviarEntregado(any());
        verify(envio, never()).enviarDineroLiberado(any());
    }

    @Test
    @DisplayName("Entregado sin transacción: envía en el acto con los datos copiados y se hace cargo de la nota")
    void entregadoCopiaDatos() {
        when(envio.compradorHabilitado()).thenReturn(true);

        assertThat(aviso.pedidoEntregado(pedido, "  Lo dejamos en la casetilla  ")).isTrue();

        ArgumentCaptor<EntregaCorreoDatos> captor = ArgumentCaptor.forClass(EntregaCorreoDatos.class);
        verify(envio).enviarEntregado(captor.capture());
        EntregaCorreoDatos d = captor.getValue();
        assertThat(d.pedidoId()).isEqualTo(31L);
        assertThat(d.numeroPedido()).isEqualTo("HC-2040");
        assertThat(d.nombreComprador()).isEqualTo("Sofía");
        assertThat(d.correoComprador()).isEqualTo("sofia@ejemplo.test");
        assertThat(d.tienda()).isEqualTo("Tienda Luna");
        assertThat(d.envioPropio()).isTrue();
        assertThat(d.notaTienda()).isEqualTo("Lo dejamos en la casetilla");
        assertThat(d.esPrueba()).isFalse();
    }

    @Test
    @DisplayName("Dentro de una transacción el correo espera al commit: si se revierte, no sale")
    void esperaAlCommit() {
        when(envio.compradorHabilitado()).thenReturn(true);
        when(envio.negocioHabilitado()).thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            aviso.pedidoEntregado(pedido, null);
            aviso.dineroLiberado(pedido, 18_350);
            verify(envio, never()).enviarEntregado(any());
            verify(envio, never()).enviarDineroLiberado(any());

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCommit();
            }
            verify(envio).enviarEntregado(any());
            ArgumentCaptor<LiberacionCorreoDatos> captor = ArgumentCaptor.forClass(LiberacionCorreoDatos.class);
            verify(envio).enviarDineroLiberado(captor.capture());
            assertThat(captor.getValue().montoLiberado()).isEqualTo(18_350L);
            assertThat(captor.getValue().correoNegocio()).isEqualTo("tienda@ejemplo.test");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("Dinero liberado sin monto nuevo (ya acreditado, prueba, efectivo): no hay correo")
    void sinMontoNoHayCorreo() {
        when(envio.negocioHabilitado()).thenReturn(true);

        aviso.dineroLiberado(pedido, 0);
        aviso.dineroLiberado(null, 1000);

        verify(envio, never()).enviarDineroLiberado(any());
    }

    @Test
    @DisplayName("Si copiar los datos falla, no rompe la transacción y deja salir el seguimiento genérico")
    void falloAlCopiar() {
        when(envio.compradorHabilitado()).thenReturn(true);
        Pedido roto = mock(Pedido.class);
        when(roto.getUsuarioFinal()).thenThrow(new IllegalStateException("proxy sin sesión"));

        assertThat(aviso.pedidoEntregado(roto, "nota")).isFalse();
        verify(envio, never()).enviarEntregado(any());
    }
}
