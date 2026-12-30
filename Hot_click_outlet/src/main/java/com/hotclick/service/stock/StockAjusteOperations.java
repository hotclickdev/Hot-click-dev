package com.hotclick.service.stock;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.dto.stock.AjusteEntradaRequest;
import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Producto;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import com.hotclick.utils.LimitesProducto;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class StockAjusteOperations {

    private static final Logger log = LoggerFactory.getLogger(StockAjusteOperations.class);

    @Autowired private ProductoRepository productoRepository;
    @Autowired private MovimientoStockRepository movimientoStockRepository;
    @Autowired private StockMovimientoSupport movimientoSupport;

    /** Opcional: en pruebas sin Spring queda null y el refresh se omite (mismas firmas públicas). */
    @Autowired(required = false)
    private EntityManager entityManager;

    /**
     * La fila se bloqueó con FOR UPDATE, pero si la entidad ya estaba en la sesión L1 (cargada antes sin lock)
     * la copia puede estar stale: refresh sobreescribe stockActual/stockReservado/@Version con la fila bloqueada.
     */
    private void refrescarDesdeFilaBloqueada(Producto producto) {
        if (entityManager != null && entityManager.contains(producto)) {
            entityManager.refresh(producto);
        }
    }

    /**
     * Ajuste manual de entrada (reposición de inventario).
     */
    @Transactional
    public void ajustarEntrada(Object source, Long productoId, int cantidad, String notas, String operadorCorreo) {
        ajustarEntrada(source, productoId, cantidad, notas, "ajuste-manual", operadorCorreo);
    }

    /** Igual que el ajuste manual, pero con la referencia del documento de origen (p. ej. la venta POS anulada). */
    @Transactional
    public void ajustarEntrada(Object source, Long productoId, int cantidad, String notas, String referencia,
                               String operadorCorreo) {
        ajustarEntrada(source, productoId, cantidad, notas, referencia, null, null, operadorCorreo);
    }

    /** QA P-07: reposición que además deja referencia_tipo/referencia_id (p. ej. anulación POS → pedido). */
    @Transactional
    public void ajustarEntrada(Object source, Long productoId, int cantidad, String notas, String referencia,
                               String referenciaTipo, Long referenciaId, String operadorCorreo) {
        Producto producto = productoRepository.findByIdForUpdate(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", productoId));
        refrescarDesdeFilaBloqueada(producto);
        if (producto.getEstado() != Constants.ESTADO_ACTIVO) {
            throw new IllegalStateException("Producto no activo");
        }
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor a 0");
        }
        int actAntes   = producto.getStockActual();
        int actDespues;
        try {
            actDespues = Math.addExact(actAntes, cantidad);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("La cantidad excede el maximo de stock");
        }
        producto.setStockActual(actDespues);
        productoRepository.save(producto);

        MovimientoStock m = movimientoSupport.buildMovimiento(producto, MovimientoStock.AJUSTE_ENTRADA, cantidad,
            actAntes, actDespues, producto.getStockReservado(), producto.getStockReservado(),
            referencia, operadorCorreo);
        m.setNotas(notas);
        if (referenciaTipo != null) m.setReferenciaTipo(referenciaTipo);
        if (referenciaId != null) m.setReferenciaId(referenciaId);
        movimientoStockRepository.save(m);

        movimientoSupport.publicarCambioStock(source, producto, actDespues);

        log.info("Ajuste entrada — producto id={}: actual {} → {}", productoId, actAntes, actDespues);
    }

    /**
     * Fija stockActual a la existencia física contada (chequeo de inventario).
     * Registra AJUSTE_ENTRADA o AJUSTE_SALIDA según el delta contra el sistema.
     * Usado por el chequeo semanal del bot de Telegram.
     */
    @Transactional
    public void ajustarAExistencia(Object source, Long productoId, int cantidadReal, String referencia, String operadorCorreo) {
        Producto producto = productoRepository.findByIdForUpdate(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", productoId));
        refrescarDesdeFilaBloqueada(producto);
        if (producto.getEstado() != Constants.ESTADO_ACTIVO) {
            throw new IllegalStateException("Producto no activo");
        }
        int actAntes = producto.getStockActual();
        if (actAntes == cantidadReal) return;

        int delta = cantidadReal - actAntes;
        producto.setStockActual(cantidadReal);
        productoRepository.save(producto);

        MovimientoStock m = movimientoSupport.buildMovimiento(producto,
            delta > 0 ? MovimientoStock.AJUSTE_ENTRADA : MovimientoStock.AJUSTE_SALIDA,
            Math.abs(delta),
            actAntes, cantidadReal,
            producto.getStockReservado(), producto.getStockReservado(),
            referencia, operadorCorreo);
        m.setNotas("Conteo físico de inventario");
        movimientoStockRepository.save(m);

        movimientoSupport.publicarCambioStock(source, producto, cantidadReal);

        log.info("Ajuste a existencia — producto id={}: actual {} → {}", productoId, actAntes, cantidadReal);
    }

    /**
     * Ajuste RELATIVO bajo bloqueo de fila (edicion de producto con stockBase): suma {@code delta} al stock
     * vigente, nunca fija un absoluto. Rechaza si el stock quedaria negativo. Deja movimiento de kardex.
     */
    @Transactional
    public void ajustarPorDelta(Object source, Long productoId, int delta, String referencia, String notas,
                                String operadorCorreo) {
        if (delta == 0) return;
        if (Math.abs((long) delta) > AjusteEntradaRequest.CANTIDAD_MAX) {
            throw new IllegalArgumentException("El cambio de stock no puede superar " + AjusteEntradaRequest.CANTIDAD_MAX
                + " unidades por edicion. Usá una entrada de stock o dividilo en varios cambios.");
        }
        Producto producto = productoRepository.findByIdForUpdate(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", productoId));
        refrescarDesdeFilaBloqueada(producto);
        int actAntes = producto.getStockActual();
        long despues = (long) actAntes + delta;
        if (despues < 0) {
            throw new IllegalArgumentException("No se puede bajar el stock en " + Math.abs(delta)
                + ": ahora hay " + actAntes + " (hubo ventas desde que abriste el formulario). Recargá e intentá de nuevo.");
        }
        // N-031: solo al subir; un stock que ya estaba sobre el tope se puede bajar.
        if (delta > 0) LimitesProducto.exigirStock(despues);
        int actDespues = (int) despues;
        producto.setStockActual(actDespues);
        productoRepository.save(producto);

        MovimientoStock m = movimientoSupport.buildMovimiento(producto,
            delta > 0 ? MovimientoStock.AJUSTE_ENTRADA : MovimientoStock.AJUSTE_SALIDA,
            Math.abs(delta), actAntes, actDespues,
            producto.getStockReservado(), producto.getStockReservado(),
            referencia, operadorCorreo);
        m.setNotas(notas);
        movimientoStockRepository.save(m);

        movimientoSupport.publicarCambioStock(source, producto, actDespues);
        log.info("Ajuste por delta — producto id={}: actual {} → {}", productoId, actAntes, actDespues);
    }
}
