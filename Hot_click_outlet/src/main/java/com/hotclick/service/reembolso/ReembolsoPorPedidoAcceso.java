package com.hotclick.service.reembolso;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoReembolso;
import com.hotclick.model.PedidoRetencionOnvo;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoReembolsoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.PedidoRetencionOnvoRepository;

/**
 * Escrituras del reembolso por pedido, aparte de la lógica (que recorre el grupo ya cargado y bloqueado). Sin bucles
 * acá: cada método es una sola llamada al repositorio. Clase simple, la crea {@link ReembolsoPorPedidoService} con sus
 * propios repositorios.
 */
final class ReembolsoPorPedidoAcceso {

    private final PedidoRepository pedidos;
    private final PagoRepository pagos;
    private final PedidoReembolsoRepository reembolsos;

    ReembolsoPorPedidoAcceso(PedidoRepository pedidos, PagoRepository pagos, PedidoReembolsoRepository reembolsos) {
        this.pedidos = pedidos;
        this.pagos = pagos;
        this.reembolsos = reembolsos;
    }

    void guardarPedido(Pedido pedido) { pedidos.save(pedido); }

    void guardarPago(Pago pago) { pagos.save(pago); }

    PedidoReembolso guardarFila(PedidoReembolso fila) { return reembolsos.save(fila); }

    /** La retención es opcional (repositorio inyectado aparte), por eso llega como parámetro. */
    static void guardarRetencion(PedidoRetencionOnvoRepository repo, PedidoRetencionOnvo retencion) {
        repo.save(retencion);
    }
}
