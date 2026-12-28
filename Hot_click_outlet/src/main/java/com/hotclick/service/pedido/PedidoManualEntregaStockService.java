package com.hotclick.service.pedido;

import com.hotclick.model.MovimientoStock;
import com.hotclick.model.OrigenPedido;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.stock.StockMovimientoSupport;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * P-07: un pedido MANUAL que se marca ENTREGADO (al crearlo o después) descuenta stock_actual y deja un
 * movimiento VENTA con referencia al pedido. Idempotente: {@code stockDescontadoEn} no nulo (ya descontó
 * aquí o al confirmar el pago) → no hace nada. El llamador tiene el pedido con FOR UPDATE o recién creado.
 */
@Service
public class PedidoManualEntregaStockService {

    private static final Logger log = LoggerFactory.getLogger(PedidoManualEntregaStockService.class);
    public static final String REFERENCIA_TIPO = "PEDIDO";

    @Autowired private ProductoRepository productoRepository;
    @Autowired private StockMovimientoSupport movimientoSupport;
    // Null-safe en pruebas unitarias sin Spring (igual que StockReservationService).
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

    /** @return true si descontó en esta llamada. */
    @Transactional
    public boolean descontarSiCorresponde(Object source, Pedido pedido, String operadorCorreo) {
        if (pedido == null || pedido.getStockDescontadoEn() != null) return false;
        if (!Constants.PEDIDO_ENTREGADO.equals(pedido.getEstadoPedido())) return false;
        if (!OrigenPedido.MANUAL.codigo().equals(pedido.getOrigen())) return false;
        List<PedidoItem> items = pedido.getItems() == null ? List.of() : pedido.getItems().stream()
            .filter(i -> i.getProducto() != null && i.getProducto().getId() != null
                && i.getCantidad() != null && i.getCantidad() > 0)
            .sorted(Comparator.comparing(i -> i.getProducto().getId())) // orden fijo de locks (P-05)
            .toList();
        if (items.isEmpty()) {
            pedido.setStockDescontadoEn(LocalDateTime.now(Constants.ZONA_CR));
            return true;
        }
        // Un solo SELECT FOR UPDATE ordenado por id (P-05) en vez de un lock por ítem (SCALE1, sin N+1).
        // QA-CONC-1: los productos pre-cargados con los ítems quedan en L1 con datos viejos; si quedaran
        // gestionados, la consulta devolvería esa misma instancia y el flush chocaría con @Version. Se
        // desvinculan de la sesión antes de bloquear; la consulta ya trae estado y @Version actuales de BD,
        // así que no hace falta refresh (evita un SELECT extra por producto).
        if (entityManager != null) {
            items.stream().map(PedidoItem::getProducto).distinct()
                .filter(p -> entityManager.contains(p))
                .forEach(entityManager::detach);
        }
        Map<Long, Producto> porId = new HashMap<>();
        productoRepository.findAllByIdsForUpdate(items.stream().map(i -> i.getProducto().getId()).distinct().toList())
            .forEach(p -> porId.put(p.getId(), p));
        Map<Long, Producto> tocados = new LinkedHashMap<>();
        List<MovimientoStock> movimientos = new ArrayList<>();
        for (PedidoItem item : items) {
            Producto producto = porId.get(item.getProducto().getId());
            if (producto == null) continue;
            item.setProducto(producto); // el item referencia la instancia fresca (no la detached con stock viejo)
            int antes = producto.getStockActual() != null ? producto.getStockActual() : 0;
            int cantidad = Math.min(item.getCantidad(), Math.max(0, antes)); // nunca deja stock negativo
            int faltante = item.getCantidad() - cantidad;
            if (faltante > 0) {
                // Comportamiento elegido: NO bloquear la entrega (ya ocurrió físicamente; bloquearla dejaría el
                // pedido sin descontar y abriría un segundo descuento al reintentar). Se descuenta lo que hay,
                // stock nunca negativo, stockDescontadoEn se marca una sola vez y el faltante queda visible:
                // en la respuesta (advertenciasStock), en las notas del movimiento y en el log.
                String aviso = avisoFaltante(producto, item.getCantidad(), cantidad);
                pedido.agregarAdvertenciaStock(aviso);
                log.warn("[P-07] pedido manual {}: producto {} sin stock suficiente (pedidas {}, descontadas {})",
                    pedido.getId(), producto.getId(), item.getCantidad(), cantidad);
            }
            int despues = antes - cantidad;
            producto.setStockActual(despues);
            if (Boolean.TRUE.equals(producto.getEsUnico()) && cantidad > 0) producto.setVendido(true);
            if (despues <= 0) producto.setVisibleCatalogo(false);
            tocados.put(producto.getId(), producto);

            int res = producto.getStockReservado() != null ? producto.getStockReservado() : 0;
            MovimientoStock m = movimientoSupport.buildMovimiento(producto, MovimientoStock.VENTA, cantidad,
                antes, despues, res, res, pedido.getNumeroPedido(), operadorCorreo);
            m.setReferenciaTipo(REFERENCIA_TIPO);
            m.setReferenciaId(pedido.getId());
            String notas = "Entrega de pedido manual " + Objects.toString(pedido.getNumeroPedido(), "");
            if (faltante > 0) notas += " — FALTANTE: " + faltante + " sin stock (revisar inventario)";
            m.setNotas(notas);
            movimientos.add(m);
        }
        persistir(source, tocados.values(), movimientos);
        pedido.setStockDescontadoEn(LocalDateTime.now(Constants.ZONA_CR));
        return true;
    }

    /** Mensaje de la respuesta al admin: si hubo faltante, lo antepone para que sea visible en el toast. */
    public static String mensajeConAvisos(String base, Pedido pedido) {
        if (pedido == null || pedido.getAdvertenciasStock() == null || pedido.getAdvertenciasStock().isEmpty()) return base;
        return base + ". Atención: " + String.join(" ", pedido.getAdvertenciasStock());
    }

    static String avisoFaltante(Producto producto, int pedidas, int descontadas) {
        String nombre = producto.getNombreProducto() != null && !producto.getNombreProducto().isBlank()
            ? producto.getNombreProducto() : "producto " + producto.getId();
        return "Stock insuficiente para " + nombre + ": se entregaron " + pedidas + " pero solo había "
            + descontadas + ". El stock quedó en 0; revisá el inventario.";
    }

    /**
     * Los productos vienen del SELECT FOR UPDATE dentro de esta transacción: quedan gestionados y JPA
     * los escribe al commit (dirty checking). Los movimientos se guardan en lote.
     */
    private void persistir(Object source, java.util.Collection<Producto> productos, List<MovimientoStock> movimientos) {
        if (productos.isEmpty()) return;
        movimientoSupport.guardarLote(movimientos);
        productos.forEach(p -> movimientoSupport.publicarCambioStock(source, p, p.getStockActual() != null ? p.getStockActual() : 0));
    }
}
