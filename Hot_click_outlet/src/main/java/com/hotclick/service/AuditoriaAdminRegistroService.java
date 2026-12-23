package com.hotclick.service;

import com.hotclick.model.AuditoriaAdmin;
import com.hotclick.repository.AuditoriaAdminRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Registra en hot_click_auditoria_admin_tb las ediciones directas que un
 * ADMIN de plataforma hace sobre recursos de negocios ajenos (pedidos,
 * productos) sin impersonar. No escribe nada cuando el actor no es ADMIN
 * (ej. un EMPRENDEDOR editando su propio negocio) — mismo criterio que el
 * bypass de {@link CompanyScope#assertCanAccessNullable}.
 *
 * <p>{@link #registrar} escribe siempre (cualquier rol), para acciones sensibles del propio negocio
 * como la confirmación manual de un pago o el cambio de estado de un pedido (SEC-05).
 */
@Service
public class AuditoriaAdminRegistroService {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaAdminRegistroService.class);

    // Tipos de acción de las acciones de administración de plataforma (F3a-003). Nunca llevan contraseñas,
    // tokens, cédulas ni datos de tarjeta: solo ids, estados y el motivo escrito por el admin.
    public static final String USUARIO_APROBADO = "USUARIO_APROBADO";
    public static final String USUARIO_RECHAZADO = "USUARIO_RECHAZADO";
    public static final String USUARIO_ELIMINADO = "USUARIO_ELIMINADO";
    public static final String USUARIO_RESTAURADO = "USUARIO_RESTAURADO";
    public static final String USUARIO_BLOQUEADO = "USUARIO_BLOQUEADO";
    public static final String USUARIO_DESBLOQUEADO = "USUARIO_DESBLOQUEADO";
    public static final String USUARIO_ROL = "USUARIO_ROL";
    public static final String USUARIO_ESTADO = "USUARIO_ESTADO";
    public static final String REEMBOLSO_ONVO = "REEMBOLSO_ONVO";
    public static final String REEMBOLSO_ONVO_RESOLUCION = "REEMBOLSO_ONVO_RESOLUCION";
    public static final String NEGOCIO_APROBADO = "NEGOCIO_APROBADO";
    public static final String NEGOCIO_RECHAZADO = "NEGOCIO_RECHAZADO";
    public static final String FLAG_ACTIVADO = "FLAG_ACTIVADO";
    public static final String FLAG_DESACTIVADO = "FLAG_DESACTIVADO";

    /** Cancelación o reembolso fuera de la política de devoluciones, con el motivo escrito por el ADMIN. */
    public static final String PEDIDO_CANCELACION_FORZADA = "PEDIDO_CANCELACION_FORZADA";
    public static final String REEMBOLSO_ONVO_FORZADO = "REEMBOLSO_ONVO_FORZADO";

    @Autowired private AuditoriaAdminRepository auditoriaAdminRepository;
    @Autowired private CompanyScope companyScope;
    @Autowired(required = false) private PlatformTransactionManager txManager;

    /**
     * Registra una acción de admin sin poder tumbar la acción de negocio: corre en transacción propia
     * (un fallo no deja la transacción de negocio marcada para rollback) y cualquier error se deja en el
     * log de error sin propagarse. Decisión de seguridad: la acción ya ocurrió; perderla por un fallo de
     * auditoría sería peor, pero el fallo queda visible en el log para corregirlo.
     */
    public void registrarAccionAdmin(String accion, String entidad, Long entidadId, Long empresaId, String detalle) {
        try {
            registrarAparte(accion, entidad, entidadId, empresaId, detalle);
        } catch (RuntimeException e) {
            log.error("[auditoria-admin] No se pudo registrar {} sobre {} {}: {}", accion, entidad, entidadId, e.toString());
        }
    }

    /**
     * Registra en transacción propia y PROPAGA el error. Para dejar constancia ANTES de una acción sensible: si no se
     * puede registrar, la acción no arranca; y si la acción después falla o se revierte, la constancia queda.
     */
    public void registrarAparte(String accion, String entidad, Long entidadId, Long empresaId, String detalle) {
        if (txManager == null) {
            registrar(accion, entidad, entidadId, empresaId, detalle);
            return;
        }
        TransactionTemplate t = new TransactionTemplate(txManager);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        t.executeWithoutResult(st -> registrar(accion, entidad, entidadId, empresaId, detalle));
    }

    public void registrarSiAdmin(String accion, String entidad, Long entidadId, Long empresaId, String detalle) {
        if (!companyScope.isAdminIT()) return;
        registrar(accion, entidad, entidadId, empresaId, detalle);
    }

    /** Registra siempre, con el usuario autenticado (ADMIN, EMPRENDEDOR o miembro) como actor. */
    public void registrar(String accion, String entidad, Long entidadId, Long empresaId, String detalle) {
        AuditoriaAdmin audit = new AuditoriaAdmin();
        audit.setAdminId(companyScope.idActorAuditoria());
        audit.setAdminEmail(companyScope.correoActorAuditoria());
        audit.setAccion(accion);
        audit.setEntidad(entidad);
        audit.setEntidadId(entidadId);
        audit.setEmpresaId(empresaId);
        audit.setDetalle(detalle != null && detalle.length() > 500 ? detalle.substring(0, 500) : detalle);
        audit.setFecha(LocalDateTime.now(Constants.ZONA_CR));
        auditoriaAdminRepository.save(audit);
    }

    /**
     * Escritura hecha dentro de «Ver como el negocio»: actor = admin original (claims del token
     * de soporte), empresa vista, método, ruta y status HTTP. La fecha es la del registro.
     */
    public void registrarEscrituraImpersonacion(Long adminOriginalId, String adminOriginalCorreo,
                                                Long empresaId, String metodo, String ruta, int status) {
        registrarEscrituraImpersonacion(adminOriginalId, adminOriginalCorreo, empresaId, metodo, ruta, status,
            "IMPERSONACION_ESCRITURA", null, null);
    }

    /**
     * QA-130-3: misma fila para escrituras aceptadas y rechazadas en solo lectura
     * ({@code IMPERSONACION_ESCRITURA_RECHAZADA}), con el id de sesión de soporte y el motivo.
     */
    public void registrarEscrituraImpersonacion(Long adminOriginalId, String adminOriginalCorreo,
                                                Long empresaId, String metodo, String ruta, int status,
                                                String accion, String sesion, String motivo) {
        AuditoriaAdmin audit = new AuditoriaAdmin();
        audit.setAdminId(adminOriginalId);
        audit.setAdminEmail(adminOriginalCorreo);
        audit.setAccion(accion);
        audit.setEntidad("HTTP");
        audit.setEmpresaId(empresaId);
        audit.setEntidadId(empresaId);
        String detalle = metodo + " " + ruta + " -> " + status + " (empresa " + empresaId + ")"
            + (sesion != null ? " [sesión " + sesion + "]" : "")
            + (motivo != null ? " Motivo: " + motivo : "");
        audit.setDetalle(detalle.length() > 500 ? detalle.substring(0, 500) : detalle);
        audit.setFecha(LocalDateTime.now(Constants.ZONA_CR));
        auditoriaAdminRepository.save(audit);
    }
}
