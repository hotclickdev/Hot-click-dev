package com.hotclick.service;

import com.hotclick.exception.StockInsuficienteException;
import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Producto;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.stock.StockAjusteOperations;
import com.hotclick.service.stock.StockMovimientoSupport;
import com.hotclick.service.stock.StockVentaOperations;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio central de inventario.
 *
 * Gestiona tres operaciones sobre stockActual / stockReservado:
 *   1. reservar()          – cuando el usuario agrega un ítem al carrito
 *   2. liberarReserva()    – cuando vacía el carrito o se cancela el checkout
 *   3. descontarPorVenta() – cuando la venta se confirma (descuenta real + libera reserva si aplica)
 *
 * Cada operación registra un MovimientoStock para auditoría completa.
 *
 * Uso de locks: este servicio opera sobre instancias de Producto ya bloqueadas
 * (vía findByIdForUpdate) por el caller. No debe llamarse sin lock previo cuando
 * se modifica stockActual o stockReservado.
 */
@Service
public class StockService {

    private static final Logger log = LoggerFactory.getLogger(StockService.class);

    @Autowired private ProductoRepository         productoRepository;
    @Autowired private MovimientoStockRepository  movimientoStockRepository;
    @Autowired private StockMovimientoSupport     movimientoSupport;
    @Autowired private StockVentaOperations       ventaOperations;
    @Autowired private StockAjusteOperations      ajusteOperations;

    // ── Operaciones públicas ─────────────────────────────────────────────────────

    /** Personalizado o bajo pedido: se vende sin stock, no se exige ni se reserva/libera. */
    static boolean sinControlDeStock(Producto producto) {
        return Boolean.TRUE.equals(producto.getEsPersonalizado());
    }

    /**
     * Incrementa stockReservado al agregar ítem al carrito.
     * Valida contra stockDisponible = stockActual − stockReservado.
     */
    @Transactional
    public void reservar(Producto producto, int cantidad, String referencia, String operadorCorreo) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad tiene que ser 1 o más.");
        }
        // MED-1 (Auditor 3): personalizado o bajo pedido se vende sin stock (política del mentor, igual que
        // StockReservationService en el checkout). Carrito de servidor y pedido de invitado no lo exigen ni lo reservan.
        if (sinControlDeStock(producto)) return;
        int disponible = producto.getStockDisponible();
        if (disponible < cantidad) {
            throw new StockInsuficienteException(producto.getNombreProducto(), disponible, cantidad);
        }

        int resAntes  = producto.getStockReservado();
        int resDespues = resAntes + cantidad;
        producto.setStockReservado(resDespues);
        productoRepository.save(producto);

        movimientoSupport.registrar(producto, MovimientoStock.RESERVA, cantidad,
            producto.getStockActual(), producto.getStockActual(),
            resAntes, resDespues,
            referencia, operadorCorreo);

        log.info("Reserva — producto id={} '{}': reservado {} → {}",
            producto.getId(), producto.getNombreProducto(), resAntes, resDespues);
    }

    /**
     * Decrementa stockReservado al vaciar/cancelar el carrito.
     * Seguro ante concurrencia: nunca baja de 0.
     */
    @Transactional
    public void liberarReserva(Producto producto, int cantidad, String referencia, String operadorCorreo) {
        if (sinControlDeStock(producto)) return; // MED-1: nunca reservó
        int resAntes   = producto.getStockReservado();
        int resDespues = Math.max(0, resAntes - cantidad);
        producto.setStockReservado(resDespues);
        productoRepository.save(producto);

        movimientoSupport.registrar(producto, MovimientoStock.LIBERACION_RESERVA, cantidad,
            producto.getStockActual(), producto.getStockActual(),
            resAntes, resDespues,
            referencia, operadorCorreo);

        log.info("Liberación reserva — producto id={} '{}': reservado {} → {}",
            producto.getId(), producto.getNombreProducto(), resAntes, resDespues);
    }

    /**
     * Descuenta stockActual tras una venta confirmada.
     * Si {@code liberarReservaPrevia=true} también decrementa stockReservado
     * (para ventas que provienen de un carrito con reserva activa).
     *
     * Precondición: el producto fue obtenido con findByIdForUpdate (lock pesimista).
     */
    @Transactional
    public void descontarPorVenta(Producto producto, int cantidad,
                                  boolean liberarReservaPrevia,
                                  String referencia, String operadorCorreo) {
        ventaOperations.descontarPorVenta(this, producto, cantidad, liberarReservaPrevia,
            referencia, operadorCorreo);
    }

    @Transactional
    public void descontarPorVentaPOS(Producto producto, int cantidad,
                                      String referencia, String operadorCorreo) {
        ventaOperations.descontarPorVentaPOS(this, producto, cantidad, referencia, operadorCorreo);
    }

    @Transactional
    public void ajustarEntrada(Long productoId, int cantidad, String notas, String operadorCorreo) {
        ajusteOperations.ajustarEntrada(this, productoId, cantidad, notas, operadorCorreo);
    }

    /** Reposición con referencia al documento de origen (QA: la anulación POS debe apuntar a la venta). */
    @Transactional
    public void ajustarEntradaConReferencia(Long productoId, int cantidad, String notas, String referencia,
                                            String operadorCorreo) {
        ajusteOperations.ajustarEntrada(this, productoId, cantidad, notas, referencia, operadorCorreo);
    }

    /** Igual, con referencia_tipo/referencia_id del documento de origen (QA: anulación POS sin referencia_tipo). */
    @Transactional
    public void ajustarEntradaConReferencia(Long productoId, int cantidad, String notas, String referencia,
                                            String referenciaTipo, Long referenciaId, String operadorCorreo) {
        ajusteOperations.ajustarEntrada(this, productoId, cantidad, notas, referencia, referenciaTipo, referenciaId,
            operadorCorreo);
    }

    @Transactional
    public void ajustarAExistencia(Long productoId, int cantidadReal, String referencia, String operadorCorreo) {
        ajusteOperations.ajustarAExistencia(this, productoId, cantidadReal, referencia, operadorCorreo);
    }

    @Transactional
    public void ajustarPorDelta(Long productoId, int delta, String referencia, String notas, String operadorCorreo) {
        ajusteOperations.ajustarPorDelta(this, productoId, delta, referencia, notas, operadorCorreo);
    }

    // ── Consulta de auditoría ────────────────────────────────────────────────────

    /** Kardex paginado: size con tope de 100 para no devolver la lista completa. */
    public Page<MovimientoStock> historialPorProducto(Long productoId, int page, int size) {
        return movimientoStockRepository.findByProductoIdOrderByFechaMovimientoDesc(
            productoId, PageRequest.of(page, Math.min(size, 100)));
    }
}
