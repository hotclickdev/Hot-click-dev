package com.hotclick.controller.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Producto;
import com.hotclick.security.VisibilidadEmpleado.Dato;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ProductoService;
import com.hotclick.service.producto.ProductoAccessGuard;
import com.hotclick.service.producto.ProductoModerationFacade;
import com.hotclick.service.producto.ProductoRequestSanitizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import static com.hotclick.controller.producto.ProductoControllerSupport.currentUserName;

/**
 * Actualización de productos del REST API.
 * Extraído bit-idéntico de ProductoWriteHandler — no cambia comportamiento.
 */
@Component
public class ProductoUpdateHandler {

    @Autowired private ProductoService    productoService;
    @Autowired private ProductoAccessGuard productoAccessGuard;
    @Autowired private ProductoModerationFacade productoModerationFacade;
    @Autowired private ProductoRequestSanitizer productoRequestSanitizer;
    @Autowired private AuditoriaAdminRegistroService auditoriaAdminRegistroService;

    @Autowired private com.hotclick.security.VisibilidadEmpleado visibilidadEmpleado;

    /** Lo que el empleado no ve no lo puede pisar: el formulario llega sin ese dato o con un cero. */
    private void conservarOcultos(Producto existente, ProductoRequestDTO dto) {
        var ocultos = visibilidadEmpleado.ocultos(existente.getEmpresaId());
        if (ocultos.contains(Dato.COSTOS)) dto.setPrecioCompra(existente.getPrecioCompra());
        if (ocultos.contains(Dato.EXISTENCIAS)) {
            dto.setStockActual(null);
            dto.setStockBase(null);
            dto.setStockMinimo(null);
        }
        if (ocultos.contains(Dato.BODEGA)) dto.setBodegaId(null);
    }

    public ResponseEntity<ResponseDTO> actualizarProducto(Long id, ProductoRequestDTO dto) {
        try {
            Producto existente = productoAccessGuard.getAccessibleProducto(id);
            conservarOcultos(existente, dto);
            productoRequestSanitizer.restringirCamposSoloAdmin(dto, productoAccessGuard.hasRole("ADMIN"));
            if (!productoModerationFacade.isTextoPermitido(dto))
                return ResponseEntity.badRequest().body(ResponseDTO.error("El contenido del producto no está permitido en la plataforma"));
            var producto = productoService.actualizarProducto(id, dto, currentUserName());
            auditoriaAdminRegistroService.registrarSiAdmin("PRODUCTO_EDITADO", "PRODUCTO",
                id, existente.getEmpresaId(), "Producto editado: " + existente.getNombreProducto());
            return ResponseEntity.ok(ResponseDTO.success("Producto actualizado", producto));
        } catch (com.hotclick.exception.TenantAccessDeniedException | com.hotclick.exception.RecursoNoEncontradoException e) {
            // BAJO área 2: producto de otra empresa = mismo 404 que inexistente (no confirma que el id existe).
            return ResponseEntity.status(404).body(ResponseDTO.error("Producto no encontrado"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(productoRequestSanitizer.mensajeAmigable(e)));
        }
    }
}
