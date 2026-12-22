package com.hotclick.service.encargofoto;

import com.hotclick.model.SolicitudServicio;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Conservación de las solicitudes que nacen en /buscar/foto: 90 días desde que se resolvieron y 180 desde que llegaron
 * si nadie las atendió. Las que están en gestión no se tocan. Primero se borra la foto y después la fila: si el
 * almacenamiento falla, la fila queda y se reintenta la noche siguiente.
 *
 * <p>Borra datos de forma definitiva, así que nace apagada ({@code hotclick.foto.encargos.retencion.enabled}).
 * La llama {@link com.hotclick.scheduler.DataRetentionScheduler}, que ya tiene su ShedLock.
 */
@Component
public class EncargoFotoRetencion {

    private static final Logger log = LoggerFactory.getLogger(EncargoFotoRetencion.class);

    static final int DIAS_RESUELTO = 90;
    static final int DIAS_SIN_ATENDER = 180;
    static final int LOTE = 200;

    private static final String VENCIDAS =
        "SELECT id_solicitud_servicio, fotos_urls FROM hot_click_solicitud_servicio_tb "
            + "WHERE origen = ? "
            + "AND ((estado IN ('ENCONTRADO', 'NO_ENCONTRADO', 'CANCELADO') AND resuelto_en < ?) "
            + "OR (estado = 'PENDIENTE' AND respondido_en IS NULL AND fecha_creacion < ?)) "
            + "ORDER BY id_solicitud_servicio LIMIT " + LOTE;

    private final boolean habilitada;
    private final JdbcTemplate jdbc;
    private final SolicitudServicioFotos fotos;

    public EncargoFotoRetencion(@Value("${hotclick.foto.encargos.retencion.enabled:false}") boolean habilitada,
                                JdbcTemplate jdbc, SolicitudServicioFotos fotos) {
        this.habilitada = habilitada;
        this.jdbc = jdbc;
        this.fotos = fotos;
    }

    private record Vencida(Long id, String fotosUrls) {}

    /** @return solicitudes borradas en esta corrida (como mucho {@value #LOTE}) */
    public int limpiar() {
        if (!habilitada) return 0;
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        List<Vencida> vencidas = jdbc.query(VENCIDAS,
            (fila, n) -> new Vencida(fila.getLong("id_solicitud_servicio"), fila.getString("fotos_urls")),
            SolicitudServicio.ORIGEN_FOTO, ahora.minusDays(DIAS_RESUELTO), ahora.minusDays(DIAS_SIN_ATENDER));

        List<Long> sinFoto = new ArrayList<>();
        for (Vencida vencida : vencidas) {
            if (fotoBorrada(vencida)) sinFoto.add(vencida.id());
        }
        if (sinFoto.isEmpty()) return 0;

        String marcas = String.join(",", Collections.nCopies(sinFoto.size(), "?"));
        int borradas = jdbc.update("DELETE FROM hot_click_solicitud_servicio_tb WHERE id_solicitud_servicio IN ("
            + marcas + ")", sinFoto.toArray());
        log.info("[retention] encargos por foto: {} eliminados con su foto", borradas);
        return borradas;
    }

    private boolean fotoBorrada(Vencida vencida) {
        try {
            fotos.eliminarFotos(vencida.fotosUrls());
            return true;
        } catch (RuntimeException e) {
            log.warn("[retention] encargo por foto {}: no se pudo borrar la foto ({})", vencida.id(), e.getClass().getSimpleName());
            return false;
        }
    }
}
