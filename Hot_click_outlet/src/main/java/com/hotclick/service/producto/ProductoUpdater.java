package com.hotclick.service.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Producto;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.ProductoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ProductoUpdater {

    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaTenantGuard bodegaTenantGuard;
    @Autowired private ProductoDtoMapper dtoMapper;
    @Autowired private ProductoCacheEvictor cacheEvictor;
    @Autowired private ProductoGuardadoNotifier guardadoNotifier;
    @Autowired private ProductoCambioAuditoria cambioAuditoria;
    @Autowired(required = false) private com.hotclick.service.StockService stockService;
    @Autowired(required = false) private com.hotclick.service.contacto.ContactoPublicoService contactoPublico;

    public Producto actualizarProducto(Object source, Long id, ProductoRequestDTO dto, String adminCorreo) {
        // Leer empresaId una sola vez antes del loop: evita LazyInitializationException
        // al acceder a p.getEmpresa() fuera de transacción (open-in-view=false, empresa=LAZY).
        Long empresaId = productoRepository.findEmpresaIdById(id).orElse(null);
        // A3: el stock solo cambia si el cliente dice desde que valor edito (stockBase); se aplica como delta
        // relativo al stock vigente, una sola vez (fuera del reintento por version), con kardex y bajo lock.
        int deltaStock = deltaStockSolicitado(dto);
        if (deltaStock < 0) exigirStockSuficiente(id, deltaStock);
        int intentos = 0;
        while (true) {
            try {
                Producto p = productoRepository.findById(id)
                    .orElseThrow(() -> new RecursoNoEncontradoException("Producto", id));
                // La bodega se valida antes de tocar la entidad: una bodega de otro negocio no se asigna (ni se lee).
                Bodega bodegaNueva = dto.getBodegaId() != null
                    ? bodegaTenantGuard.exigirDeLaEmpresa(dto.getBodegaId(), empresaId) : null;
                String nombreAntes = p.getNombreProducto();
                Integer precioAntes = p.getPrecioVenta();
                Integer stockAntes = p.getStockActual();
                if (contactoPublico != null && dto.getVideoUrl() != null) {
                    com.hotclick.utils.VideoUrlPermitida.exigirSegunPlan(dto.getVideoUrl(), contactoPublico.permiteContacto(empresaId));
                }
                dtoMapper.mapDtoToProducto(dto, p);
                if (dto.getCategoriaId() != null) {
                    p.setCategoria(categoriaRepository.findById(dto.getCategoriaId())
                        .orElseThrow(() -> new RecursoNoEncontradoException("Categoría", dto.getCategoriaId())));
                }
                if (bodegaNueva != null) {
                    p.setBodega(bodegaNueva);
                }
                Producto saved = productoRepository.save(p);
                if (deltaStock != 0 && stockService != null) {
                    stockService.ajustarPorDelta(id, deltaStock, "edicion-producto",
                        "Cambio de stock desde la edicion del producto", adminCorreo);
                    saved = productoRepository.findById(id).orElse(saved);
                    deltaStock = 0;
                }
                cambioAuditoria.anotar(saved, empresaId, nombreAntes, precioAntes, stockAntes);
                cacheEvictor.evictDashboard(empresaId);
                cacheEvictor.evictProductosPublicos();
                guardadoNotifier.publish(source, saved, empresaId);
                return saved;
            } catch (org.springframework.orm.ObjectOptimisticLockingFailureException e) {
                if (++intentos >= 3) {
                    throw new IllegalStateException("Conflicto de concurrencia al actualizar producto. Intentá de nuevo.");
                }
                try { Thread.sleep(50L * intentos); } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrumpido actualizando producto", ie);
                }
            }
        }
    }

    /** stockActual - stockBase cuando ambos vienen; 0 si falta alguno (clientes viejos, Telegram, importaciones). */
    private static int deltaStockSolicitado(ProductoRequestDTO dto) {
        if (dto.getStockActual() == null || dto.getStockBase() == null) return 0;
        return dto.getStockActual() - dto.getStockBase();
    }

    /** Falla rapido (antes de guardar nada) si la baja pedida dejaria el stock negativo con el stock vigente. */
    private void exigirStockSuficiente(Long id, int delta) {
        int actual = productoRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", id)).getStockActual();
        if (actual + delta < 0) {
            throw new IllegalArgumentException("No se puede bajar el stock en " + Math.abs(delta)
                + ": ahora hay " + actual + " (hubo ventas desde que abriste el formulario). Recargá e intentá de nuevo.");
        }
    }
}
