package com.hotclick.service.email;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registro de correos ya enviados (V287). La clave única (tipo, referencia_tipo, referencia_id, destinatario) hace que
 * un mismo correo sobre el mismo recurso salga una sola vez aunque lleguen dos eventos (webhook y llamada directa, o un
 * reintento del admin). El destinatario es un rol (COMPRADOR, NEGOCIO): nunca se guarda un correo ni un nombre.
 *
 * <p>Cada operación corre en su propia transacción: el log nunca queda atado a la del reembolso.
 */
@Service
public class NotificacionCorreoLogService {

    public static final String DESTINO_COMPRADOR = "COMPRADOR";
    public static final String DESTINO_NEGOCIO = "NEGOCIO";

    private static final String SQL_RECLAMAR =
        "INSERT INTO hot_click_notificacion_correo_log (tipo, referencia_tipo, referencia_id, destinatario) "
        + "VALUES (?, ?, ?, ?) ON CONFLICT (tipo, referencia_tipo, referencia_id, destinatario) DO NOTHING";
    private static final String SQL_LIBERAR =
        "DELETE FROM hot_click_notificacion_correo_log "
        + "WHERE tipo = ? AND referencia_tipo = ? AND referencia_id = ? AND destinatario = ?";

    private final JdbcTemplate jdbc;

    public NotificacionCorreoLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true si esta llamada reservó el envío (es la primera); false si ya estaba reservado o enviado. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean reclamar(String tipo, String referenciaTipo, Long referenciaId, String destinatario) {
        if (referenciaId == null) return false;
        return jdbc.update(SQL_RECLAMAR, tipo, referenciaTipo, referenciaId, destinatario) > 0;
    }

    /** Devuelve la reserva cuando el envío falló, para que un reintento pueda mandarlo. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void liberar(String tipo, String referenciaTipo, Long referenciaId, String destinatario) {
        if (referenciaId == null) return;
        jdbc.update(SQL_LIBERAR, tipo, referenciaTipo, referenciaId, destinatario);
    }
}
