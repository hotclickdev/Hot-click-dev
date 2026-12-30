package com.hotclick.scheduler;

import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.email.EntregaCorreoDatos;
import com.hotclick.service.email.EntregaCorreoEnvio;
import com.hotclick.utils.Constants;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("RecordatorioRecibidoScheduler — recordatorios de confirmar recibido (3 y 7 días)")
class RecordatorioRecibidoSchedulerTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 18);

    private final PedidoRepository repo = mock(PedidoRepository.class);
    private final EntregaCorreoEnvio envio = mock(EntregaCorreoEnvio.class);
    private final RecordatorioRecibidoScheduler scheduler = new RecordatorioRecibidoScheduler(repo, envio);

    private static Pedido pedido(long id) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setNumeroPedido("HC-" + id);
        p.setMetodoEnvio(Constants.ENVIO_PROPIO_NEGOCIO);
        p.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        return p;
    }

    @Test
    @DisplayName("Ventanas acotadas: 1.º entre 3 y 6 días, 2.º entre 7 y 14 días desde la entrega")
    void ventanas() {
        when(repo.findEnvioPropioSinConfirmar(any(), any())).thenReturn(List.of());

        scheduler.recordar(HOY);

        verify(repo).findEnvioPropioSinConfirmar(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 15));
        verify(repo).findEnvioPropioSinConfirmar(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 11));
    }

    @Test
    @DisplayName("Manda el número de recordatorio que corresponde a cada ventana y cuenta solo los que salieron")
    void numeroPorVentana() {
        Pedido reciente = pedido(1);
        Pedido viejo = pedido(2);
        when(repo.findEnvioPropioSinConfirmar(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 15))).thenReturn(List.of(reciente));
        when(repo.findEnvioPropioSinConfirmar(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 11))).thenReturn(List.of(viejo));
        when(envio.enviarRecordatorio(any(EntregaCorreoDatos.class), eq(1))).thenReturn(true);
        when(envio.enviarRecordatorio(any(EntregaCorreoDatos.class), eq(2))).thenReturn(false); // ya enviado antes

        assertThat(scheduler.recordar(HOY)).isEqualTo(1);

        verify(envio).enviarRecordatorio(org.mockito.ArgumentMatchers.argThat(d -> d.pedidoId() == 1L && d.envioPropio()), eq(1));
        verify(envio).enviarRecordatorio(org.mockito.ArgumentMatchers.argThat(d -> d.pedidoId() == 2L), eq(2));
    }

    @Test
    @DisplayName("Un pedido que falla no corta la tanda")
    void falloNoCorta() {
        when(repo.findEnvioPropioSinConfirmar(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 15)))
            .thenReturn(List.of(pedido(1), pedido(2)));
        when(repo.findEnvioPropioSinConfirmar(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 11))).thenReturn(List.of());
        when(envio.enviarRecordatorio(org.mockito.ArgumentMatchers.argThat(d -> d != null && d.pedidoId() == 1L), anyInt()))
            .thenThrow(new IllegalStateException("x"));
        when(envio.enviarRecordatorio(org.mockito.ArgumentMatchers.argThat(d -> d != null && d.pedidoId() == 2L), anyInt()))
            .thenReturn(true);

        assertThat(scheduler.recordar(HOY)).isEqualTo(1);
    }

    @Test
    @DisplayName("El job solo existe con el interruptor del comprador encendido y tiene ShedLock")
    void condicionYLock() throws NoSuchMethodException {
        ConditionalOnProperty cond = RecordatorioRecibidoScheduler.class.getAnnotation(ConditionalOnProperty.class);
        assertThat(cond.name()).containsExactly("hotclick.correos.entrega-comprador.enabled");
        assertThat(cond.havingValue()).isEqualTo("true");
        assertThat(cond.matchIfMissing()).isFalse();
        SchedulerLock lock = RecordatorioRecibidoScheduler.class.getMethod("recordarPendientes").getAnnotation(SchedulerLock.class);
        assertThat(lock.name()).isEqualTo("recordatorio_confirmar_recibido");
    }
}
