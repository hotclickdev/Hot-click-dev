package com.hotclick.service.reposicion;

import com.hotclick.model.Producto;
import com.hotclick.model.SuscripcionReposicion;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SuscripcionReposicionRepository;
import com.hotclick.service.ResendEmailService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Envía el correo «¡Volvió!» a cada suscripción pendiente de un producto repuesto.
 * Cada suscripción se reclama con un UPDATE condicional (notificado = false → true) antes de
 * enviar: dos reposiciones simultáneas no mandan el correo dos veces. Si el envío falla, la
 * suscripción se libera para que la próxima reposición lo intente de nuevo.
 */
@Service
public class AvisoReposicionService {

    private static final Logger log = LoggerFactory.getLogger(AvisoReposicionService.class);

    private final SuscripcionReposicionRepository suscripciones;
    private final ProductoRepository productos;
    private final ResendEmailService email;
    private final ReposicionEmailBuilder plantilla;

    public AvisoReposicionService(SuscripcionReposicionRepository suscripciones,
                                  ProductoRepository productos,
                                  ResendEmailService email,
                                  ReposicionEmailBuilder plantilla) {
        this.suscripciones = suscripciones;
        this.productos = productos;
        this.email = email;
        this.plantilla = plantilla;
    }

    @Async("taskExecutor")
    public void avisarSuscriptores(Long productoId) {
        Producto producto = productos.findById(productoId).orElse(null);
        if (producto == null) return;
        // La suscripción queda pendiente para cuando sí se pueda abrir.
        if (!visibleEnCatalogo(producto) || !tiendaAbierta(productoId)) return;
        int stock = (producto.getStockActual() != null ? producto.getStockActual() : 0)
            - (producto.getStockReservado() != null ? producto.getStockReservado() : 0);
        if (stock <= 0) return;
        List<SuscripcionReposicion> pendientes = suscripciones.findByProducto_IdAndNotificadoFalse(productoId);
        if (pendientes.isEmpty()) return;

        String asunto = plantilla.asunto(producto);
        String html = plantilla.html(producto);
        int enviados = 0;
        int fallidos = 0;
        for (SuscripcionReposicion s : pendientes) {
            if (s.getCorreo() == null || s.getCorreo().isBlank()) continue;
            boolean reclamado = false;
            try {
                if (suscripciones.reclamarParaAviso(s.getId(), LocalDateTime.now(Constants.ZONA_CR)) == 0) {
                    continue; // otra reposición concurrente ya la tomó
                }
                reclamado = true;
                email.send(s.getCorreo(), asunto, html);
                enviados++;
            } catch (RuntimeException e) {
                fallidos++;
                log.warn("[avisar-reposicion] producto {} — falló la suscripción {}: {}",
                    productoId, s.getId(), e.getClass().getSimpleName());
                // Solo se libera si este hilo logró reclamarla: si el reclamo falló, liberar sin
                // condición podría revertir un aviso ya enviado por otra reposición concurrente.
                if (reclamado) {
                    try {
                        suscripciones.liberarAviso(s.getId());
                    } catch (RuntimeException ex) {
                        log.warn("[avisar-reposicion] producto {} — falló la liberación de la suscripción {}: {}",
                            productoId, s.getId(), ex.getClass().getSimpleName());
                    }
                }
            }
        }
        log.info("[avisar-reposicion] producto {} repuesto — {} aviso(s) enviados, {} fallido(s)",
            productoId, enviados, fallidos);
    }

    /** El negocio también cuenta: la ficha de una tienda oculta o pausada no se puede abrir. */
    private boolean tiendaAbierta(Long productoId) {
        return productos.esPublicable(productoId)
            && productos.contarDeTiendasPausadas(List.of(productoId)) == 0;
    }

    /** Misma regla de CatalogoPublicoGate.SQL_PRODUCTO: activo (estado 1), visible en catálogo y sin vender. */
    private boolean visibleEnCatalogo(Producto producto) {
        return producto.getEstado() != null && producto.getEstado() == Constants.ESTADO_ACTIVO
            && Boolean.TRUE.equals(producto.getVisibleCatalogo())
            && !Boolean.TRUE.equals(producto.getVendido());
    }
}
