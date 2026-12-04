package com.hotclick.service.moderacion;

import com.hotclick.model.Producto;
import com.hotclick.service.ModeracionAdminAvisoService;
import com.hotclick.service.ModeracionAvisoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Avisos al vendedor y al admin cuando el filtro oculta productos por una foto rechazada. Sin la foto ni su URL.
 * Se llama después de confirmar la transacción: el I/O externo nunca va dentro de ella.
 */
@Component
public class AvisosProductoOculto {

    private static final Logger log = LoggerFactory.getLogger(AvisosProductoOculto.class);

    private final ModeracionAvisoService vendedor;
    private final ModeracionAdminAvisoService admin;

    public AvisosProductoOculto(ModeracionAvisoService vendedor, ModeracionAdminAvisoService admin) {
        this.vendedor = vendedor;
        this.admin = admin;
    }

    void avisarTodos(List<Producto> ocultados, Long imagenId) {
        for (Producto p : ocultados) avisar(p, imagenId);
    }

    private void avisar(Producto p, Long imagenId) {
        try {
            vendedor.avisarProductoModerado(p.getEmpresaId(), p.getNombreProducto(), true,
                ProductoOcultoPorFoto.TEXTO_VENDEDOR);
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudo avisar al vendedor (producto={}): {}", p.getId(),
                e.getClass().getSimpleName());
        }
        admin.avisarProductoOcultoPorFoto(p.getId(), p.getNombreProducto(), p.getEmpresaId(), imagenId);
    }
}
