package com.hotclick.controller.producto;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Producto;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ProductoService;
import com.hotclick.service.producto.ProductoAccessGuard;
import com.hotclick.service.producto.ProductoModerationFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * Eliminación de productos y subida de imagen del REST API.
 * Extraído bit-idéntico de ProductoWriteHandler — no cambia comportamiento.
 */
@Component
public class ProductoDeleteImagenHandler {

    private static final Logger log = LoggerFactory.getLogger(ProductoDeleteImagenHandler.class);

    @Autowired private ProductoService    productoService;
    @Autowired private ProductoAccessGuard productoAccessGuard;
    @Autowired private ProductoModerationFacade productoModerationFacade;
    @Autowired private com.hotclick.service.storage.MiniaturaImagenService miniaturaImagenService;
    @Autowired private AuditoriaAdminRegistroService auditoriaAdminRegistroService;

    public ResponseEntity<ResponseDTO> subirImagen(MultipartFile file) {
        if (file == null || file.isEmpty())
            return ResponseEntity.badRequest().body(ResponseDTO.error("No se recibió ningún archivo"));
        try {
            String url = productoModerationFacade.subirImagen(file);
            return ResponseEntity.ok(ResponseDTO.success("Imagen subida", Map.of("url", url)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.error("[productos/imagen] Error al subir: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al subir imagen: " + e.getMessage()));
        }
    }

    /** Miniatura WebP de una foto ya publicada (ver MiniaturaImagenService). Best effort: el front ignora el fallo. */
    public ResponseEntity<ResponseDTO> subirMiniatura(String url, MultipartFile thumb) {
        try {
            String urlMiniatura = miniaturaImagenService.subir(url, thumb);
            return ResponseEntity.ok(ResponseDTO.success("Miniatura guardada", Map.of("url", urlMiniatura)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.warn("[productos/imagen/miniatura] no se guardó: {}", e.getClass().getSimpleName());
            return ResponseEntity.internalServerError().body(ResponseDTO.error("No se pudo guardar la miniatura"));
        }
    }

    public ResponseEntity<ResponseDTO> eliminarProducto(Long id) {
        try {
            Producto existente = productoAccessGuard.getAccessibleProducto(id);
            productoService.eliminarProducto(id);
            auditoriaAdminRegistroService.registrarSiAdmin("PRODUCTO_ELIMINADO", "PRODUCTO",
                id, existente.getEmpresaId(), "Producto eliminado: " + existente.getNombreProducto());
            return ResponseEntity.ok(ResponseDTO.success("Producto eliminado", null));
        } catch (com.hotclick.exception.TenantAccessDeniedException | com.hotclick.exception.RecursoNoEncontradoException e) {
            // BAJO área 2: producto de otra empresa = mismo 404 que inexistente (no confirma que el id existe).
            return ResponseEntity.status(404).body(ResponseDTO.error("Producto no encontrado"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }
}
