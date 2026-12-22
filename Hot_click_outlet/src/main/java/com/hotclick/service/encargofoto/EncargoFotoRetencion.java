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
    /** Filas por vuelta: chico para que pase poco tiempo entre leer una fila, borrar su foto y borrarla. */
    static final int LOTE = 20;
    static final int MAX_BORRADAS = 200;
    static final int MAX_EXAMINADAS = 1000;

    private static final String VENCIDA =
        "origen = ? "
            + "AND ((estado IN ('ENCONTRADO', 'NO_ENCONTRADO', 'CANCELADO') AND resuelto_en < ?) "
            + "OR (estado = 'PENDIENTE' AND respondido_en IS NULL AND fecha_creacion < ?))";

    /** Avanza por id: las filas cuya foto no se puede borrar no tapan a las que siguen. */
    private static final String SIGUIENTES =
        "SELECT id_solicitud_servicio, fotos_urls FROM hot_click_solicitud_servicio_tb "
            + "WHERE id_solicitud_servicio > ? AND " + VENCIDA + " ORDER BY id_solicitud_servicio LIMIT " + LOTE;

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

    /** @return solicitudes borradas en esta corrida (como mucho {@value #MAX_BORRADAS}) */
    public int limpiar() {
        if (!habilitada) return 0;
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        LocalDateTime cierre = ahora.minusDays(DIAS_RESUELTO);
        LocalDateTime llegada = ahora.minusDays(DIAS_SIN_ATENDER);
        long ultimo = 0;
        int borradas = 0;
        int examinadas = 0;
        List<Vencida> lote;
        do {
            lote = jdbc.query(SIGUIENTES,
                (fila, n) -> new Vencida(fila.getLong("id_solicitud_servicio"), fila.getString("fotos_urls")),
                ultimo, SolicitudServicio.ORIGEN_FOTO, cierre, llegada);
            if (lote.isEmpty()) break;
            ultimo = lote.get(lote.size() - 1).id();
            examinadas += lote.size();
            borradas += borrarLote(lote, cierre, llegada);
        } while (lote.size() == LOTE && borradas <= MAX_BORRADAS - LOTE && examinadas < MAX_EXAMINADAS);
        if (borradas > 0) log.info("[retention] encargos por foto: {} eliminados con su foto", borradas);
        return borradas;
    }

    /** El DELETE repite la condición: si el administrador reabrió o respondió una fila mientras tanto, se queda. */
    private int borrarLote(List<Vencida> lote, LocalDateTime cierre, LocalDateTime llegada) {
        List<Object> parametros = new ArrayList<>();
        for (Vencida vencida : lote) {
            if (fotoBorrada(vencida)) parametros.add(vencida.id());
        }
        if (parametros.isEmpty()) return 0;
        String marcas = String.join(",", Collections.nCopies(parametros.size(), "?"));
        parametros.addAll(List.of(SolicitudServicio.ORIGEN_FOTO, cierre, llegada));
        return jdbc.update("DELETE FROM hot_click_solicitud_servicio_tb WHERE id_solicitud_servicio IN ("
            + marcas + ") AND " + VENCIDA, parametros.toArray());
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
