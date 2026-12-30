package com.hotclick.service.pedido;

import com.hotclick.model.Pedido;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class PedidoFechaEntregaTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 13);

    @Test
    @DisplayName("ENTREGADO sin fecha → se llena con hoy")
    void entregadoSinFecha() {
        Pedido p = new Pedido();
        p.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        PedidoFechaEntrega.registrarSiEntregado(p, HOY);
        assertThat(p.getFechaEntregaReal()).isEqualTo(HOY);
    }

    @Test
    @DisplayName("fecha previa no se pisa")
    void noPisa() {
        Pedido p = new Pedido();
        p.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        p.setFechaEntregaReal(HOY.minusDays(5));
        PedidoFechaEntrega.registrarSiEntregado(p, HOY);
        assertThat(p.getFechaEntregaReal()).isEqualTo(HOY.minusDays(5));
    }

    @Test
    @DisplayName("S-050: COMPLETADO sin fecha → se llena con hoy")
    void completadoSinFecha() {
        Pedido p = new Pedido();
        p.setEstadoPedido(Constants.PEDIDO_COMPLETADO);
        PedidoFechaEntrega.registrarSiEntregado(p, HOY);
        assertThat(p.getFechaEntregaReal()).isEqualTo(HOY);
    }

    @Test
    @DisplayName("otros estados y null no hacen nada")
    void otrosEstados() {
        Pedido p = new Pedido();
        p.setEstadoPedido(Constants.PEDIDO_ENVIADO);
        PedidoFechaEntrega.registrarSiEntregado(p, HOY);
        assertThat(p.getFechaEntregaReal()).isNull();
        PedidoFechaEntrega.registrarSiEntregado(null, HOY);
    }
}
