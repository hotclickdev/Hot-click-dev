package com.hotclick.service.solicitud;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.SolicitudServicio;
import com.hotclick.repository.SolicitudServicioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;

/**
 * Gestión de solicitudes por el administrador de la plataforma. Una solicitud no es de ningún negocio: la deja un
 * comprador o un invitado, así que el control es el rol ADMIN y no la empresa.
 */
@Service
public class SolicitudServicioAdmin {

    private static final Logger log = LoggerFactory.getLogger(SolicitudServicioAdmin.class);

    private final SolicitudServicioRepository solicitudes;
    private final SolicitudServicioFotos fotos;

    public SolicitudServicioAdmin(SolicitudServicioRepository solicitudes, SolicitudServicioFotos fotos) {
        this.solicitudes = solicitudes;
        this.fotos = fotos;
    }

    /** @throws IllegalArgumentException estado ausente o fuera de {@link SolicitudServicio#ESTADOS} */
    public SolicitudServicio cambiarEstado(Long id, Map<String, String> cambios) {
        String pedido = cambios.get("estado");
        if (pedido == null || pedido.isBlank()) throw new IllegalArgumentException("Estado requerido");
        String estado = pedido.trim().toUpperCase(Locale.ROOT);
        if (!SolicitudServicio.ESTADOS.contains(estado)) throw new IllegalArgumentException("Estado no válido");
        SolicitudServicio solicitud = buscar(id);
        solicitud.setEstado(estado);
        if (cambios.containsKey("notasAdmin")) solicitud.setNotasAdmin(cambios.get("notasAdmin"));
        return solicitudes.save(solicitud);
    }

    /**
     * Borra primero la foto y después la fila. Sin transacción: el almacenamiento es una llamada de red.
     *
     * @return false si la foto no se pudo borrar; la solicitud queda guardada para reintentar
     */
    public boolean eliminar(Long id) {
        SolicitudServicio solicitud = buscar(id);
        try {
            fotos.eliminarFotos(solicitud.getFotosUrls());
        } catch (RuntimeException e) {
            log.warn("[servicios] No se pudo borrar la foto de la solicitud {}: {}", id, e.getClass().getSimpleName());
            return false;
        }
        solicitudes.deleteById(id);
        return true;
    }

    private SolicitudServicio buscar(Long id) {
        return solicitudes.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Solicitud", id));
    }
}
