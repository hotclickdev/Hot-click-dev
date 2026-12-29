package com.hotclick.service.reembolso;

import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.stock.StockMovimientoSupport;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Repone el stock de un pedido reembolsado por ONVO o cancelado a mano después de pagado, una sola vez: solo si el
 * pedido consumió stock ({@code stockDescontadoEn}) y todavía no se repuso ({@code stockRepuestoEn}, V227).
 * <p>Devuelve exactamente lo que registraron los movimientos VENTA del pedido: la venta descuenta como mucho lo que
 * había, así que un personalizado vendido sin stock o una sobreventa no suman unidades que nunca salieron. Solo toca
 * productos de la empresa del pedido. Deja un movimiento DEVOLUCION por producto con referencia al pedido; si ya existe
 * uno (repuesto antes, p. ej. al cancelarlo), no repone otra vez: solo deja la marca. El llamador tiene el pedido con
 * FOR UPDATE y una transacción.
 */
@Service
public class ReembolsoStockService {

    private static final Logger log = LoggerFactory.getLogger(ReembolsoStockService.class);

    public static final String REFERENCIA_TIPO = "PEDIDO";

    private final ProductoRepository productoRepository;
    private final StockMovimientoSupport movimientoSupport;
    private final MovimientoStockRepository movimientoRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ReembolsoStockService(ProductoRepository productoRepository, StockMovimientoSupport movimientoSupport) {
        this(productoRepository, movimientoSupport, null);
    }

    @Autowired
    public ReembolsoStockService(ProductoRepository productoRepository, StockMovimientoSupport movimientoSupport,
                                 MovimientoStockRepository movimientoRepository) {
        this.productoRepository = productoRepository;
        this.movimientoSupport = movimientoSupport;
        this.movimientoRepository = movimientoRepository;
    }

    /** @return true si repuso unidades en esta llamada. */
    public boolean reponerSiCorresponde(Object source, Pedido pedido, String operador) {
        return reponer(source, pedido, operador, "Reembolso ONVO del pedido ");
    }

    /**
     * Repone el stock de un pedido ya pagado que se cancela a mano (F3b-012). Comparte la marca con el reembolso: si
     * después se devuelve el dinero, el stock no se repone otra vez.
     */
    public boolean reponerPorCancelacion(Object source, Pedido pedido, String operador) {
        return reponer(source, pedido, operador, "Cancelación del pedido ");
    }

    private boolean reponer(Object source, Pedido pedido, String operador, String motivo) {
        if (pedido == null || pedido.getStockDescontadoEn() == null || pedido.getStockRepuestoEn() != null) return false;
        if (movimientoRepository != null && pedido.getId() != null && movimientoRepository
                .existsByTipoMovimientoAndReferenciaTipoAndReferenciaId(MovimientoStock.DEVOLUCION, REFERENCIA_TIPO, pedido.getId())) {
            pedido.setStockRepuestoEn(LocalDateTime.now(Constants.ZONA_CR));
            return false;
        }
        Long empresaId = pedido.getEmpresaId();
        if (empresaId == null) {
            // Fail-closed, igual que el consumo: sin empresa no se sabe de quién son los productos.
            log.error("Reposición de stock rechazada: pedido {} sin empresa", pedido.getNumeroPedido());
            return false;
        }
        Map<Long, Integer> porDevolver = unidadesDescontadas(pedido);
        if (!porDevolver.isEmpty()) soltarCopiasDeSesion(pedido);
        List<Producto> productos = porDevolver.isEmpty() ? List.of()
            : productoRepository.findAllByIdsAndEmpresaForUpdate(List.copyOf(porDevolver.keySet()), empresaId);
        if (entityManager != null && !productos.isEmpty()) {
            productos.forEach(p -> {
                if (entityManager.contains(p)) entityManager.refresh(p);
            });
        }
        List<MovimientoStock> movimientos = new ArrayList<>();
        for (Producto producto : productos) {
            int cantidad = porDevolver.get(producto.getId());
            int antes = producto.getStockActual() != null ? producto.getStockActual() : 0;
            int despues = antes + cantidad;
            producto.setStockActual(despues);
            if (Boolean.TRUE.equals(producto.getEsUnico())) producto.setVendido(false);
            int res = producto.getStockReservado() != null ? producto.getStockReservado() : 0;
            MovimientoStock m = movimientoSupport.buildMovimiento(producto, MovimientoStock.DEVOLUCION, cantidad,
                antes, despues, res, res, pedido.getNumeroPedido(), operador);
            m.setReferenciaTipo(REFERENCIA_TIPO);
            m.setReferenciaId(pedido.getId());
            m.setNotas(motivo + Objects.toString(pedido.getNumeroPedido(), ""));
            movimientos.add(m);
        }
        if (!movimientos.isEmpty()) {
            movimientoSupport.guardarLote(movimientos);
            productos.forEach(p -> movimientoSupport.publicarCambioStock(source, p, p.getStockActual()));
        }
        pedido.setStockRepuestoEn(LocalDateTime.now(Constants.ZONA_CR));
        return !movimientos.isEmpty();
    }

    /**
     * Los ítems del pedido pueden traer un Producto ya cargado en la sesión con una {@code @Version} vieja (L1); el
     * {@code FOR UPDATE} devolvería esa copia obsoleta y el flush fallaría con optimistic lock. Se sueltan esas copias
     * (sin escribir: ningún producto está sucio aquí) para que el {@code FOR UPDATE} cargue la fila actual, siguiendo
     * el patrón de {@code StockReservationService.soltarCopiasDeSesion}. Los ítems conservan una referencia desvinculada
     * (solo se lee su id).
     */
    private void soltarCopiasDeSesion(Pedido pedido) {
        if (entityManager == null) return;
        if (pedido.getItems() == null) return;
        for (PedidoItem item : pedido.getItems()) {
            Producto ref = item.getProducto();
            if (ref != null && entityManager.contains(ref)) entityManager.detach(ref);
        }
    }

    /** Unidades que el pedido descontó de verdad, por producto y en orden de id (orden fijo de locks, P-05). */
    private Map<Long, Integer> unidadesDescontadas(Pedido pedido) {
        List<MovimientoStockRepository.CantidadPorProducto> ventas = movimientoRepository == null || pedido.getId() == null
            ? List.of()
            : movimientoRepository.sumarPorProducto(MovimientoStock.VENTA, REFERENCIA_TIPO, pedido.getId());
        if (ventas.isEmpty()) return unidadesSinRegistro(pedido);
        Map<Long, Integer> unidades = new TreeMap<>();
        ventas.stream().filter(v -> v.getCantidad() != null && v.getCantidad() > 0)
            .forEach(v -> unidades.put(v.getProductoId(), Math.toIntExact(v.getCantidad())));
        return unidades;
    }

    /**
     * Pedidos cobrados antes de que la venta online dejara movimiento (#545): no hay registro de lo descontado. Se usa
     * lo pedido, sin los personalizados, que se venden sin stock.
     */
    private static Map<Long, Integer> unidadesSinRegistro(Pedido pedido) {
        Map<Long, Integer> unidades = new TreeMap<>();
        if (pedido.getItems() == null) return unidades;
        for (PedidoItem item : pedido.getItems()) {
            Producto producto = item.getProducto();
            boolean cuenta = producto != null && producto.getId() != null && !Boolean.TRUE.equals(producto.getEsPersonalizado())
                && item.getCantidad() != null && item.getCantidad() > 0;
            if (cuenta) unidades.merge(producto.getId(), item.getCantidad(), Integer::sum);
        }
        return unidades;
    }
}
