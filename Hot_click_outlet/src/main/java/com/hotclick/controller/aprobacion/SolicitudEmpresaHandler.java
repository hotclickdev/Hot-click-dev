package com.hotclick.controller.aprobacion;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.EmpresaAprobacionService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.TelegramNotificacionClienteService;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Aprobación / rechazo de empresas pendientes.
 */
@Component
public class SolicitudEmpresaHandler {

    private final EmpresaRepository        empresaRepository;
    private final UsuarioRepository        usuarioRepository;
    private final NotificacionEmailService notificacionEmailService;
    private final EmpresaAprobacionService empresaAprobacionService;
    private final SolicitudAdminGuard      solicitudAdminGuard;
    private final TelegramNotificacionClienteService telegramNotificacionClienteService;

    SolicitudEmpresaHandler(EmpresaRepository empresaRepository,
                            UsuarioRepository usuarioRepository,
                            NotificacionEmailService notificacionEmailService,
                            EmpresaAprobacionService empresaAprobacionService,
                            SolicitudAdminGuard solicitudAdminGuard,
                            TelegramNotificacionClienteService telegramNotificacionClienteService) {
        this.empresaRepository        = empresaRepository;
        this.usuarioRepository        = usuarioRepository;
        this.notificacionEmailService = notificacionEmailService;
        this.empresaAprobacionService = empresaAprobacionService;
        this.solicitudAdminGuard      = solicitudAdminGuard;
        this.telegramNotificacionClienteService = telegramNotificacionClienteService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.service.AuditoriaAdminRegistroService auditoria;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.service.wallet.CuentaCobroVerificada cuentaCobroVerificada;

    /** Ficha de tienda: avisar antes de aprobar si el negocio no tiene cuenta de cobro aprobada. */
    public ResponseEntity<ResponseDTO> cuentaCobro(Long id) {
        ResponseEntity<ResponseDTO> denied = solicitudAdminGuard.denyIfNotAdmin();
        if (denied != null) return denied;
        boolean aprobada = cuentaCobroVerificada != null && cuentaCobroVerificada.buscar(id).isPresent();
        return ResponseEntity.ok(ResponseDTO.success("Cuenta de cobro", java.util.Map.of("aprobada", aprobada)));
    }

    public ResponseEntity<ResponseDTO> aprobar(Long id) {
        ResponseEntity<ResponseDTO> denied = solicitudAdminGuard.denyIfNotAdmin();
        if (denied != null) return denied;
        Optional<Empresa> opt = empresaRepository.findById(id);
        if (opt.isEmpty()) return ResponseEntity.status(404).body(ResponseDTO.error("Empresa no encontrada"));
        Empresa e = empresaAprobacionService.aprobarYPublicar(id);
        if (auditoria != null) {
            auditoria.registrarAccionAdmin(com.hotclick.service.AuditoriaAdminRegistroService.NEGOCIO_APROBADO,
                "EMPRESA", id, id, "estado " + opt.get().getEstadoEmpresa() + "→" + e.getEstadoEmpresa());
        }
        String nombreNegocio = nombreNegocio(e);
        usuarioRepository.findByEmpresaIdConRoles(e.getId()).stream()
            .filter(u -> u.getRoles().stream().anyMatch(r -> "EMPRENDEDOR".equals(r.getNombreRol())))
            .findFirst()
            .ifPresent(u -> notificacionEmailService.enviarAprobacionNegocio(
                u.getCorreo(), u.getNombre(), nombreNegocio));
        telegramNotificacionClienteService.notificarSolicitudAprobada(e.getId(), "Negocio", nombreNegocio);
        return ResponseEntity.ok(ResponseDTO.success("Empresa aprobada", null));
    }

    public ResponseEntity<ResponseDTO> rechazar(Long id, Map<String, String> body) {
        ResponseEntity<ResponseDTO> denied = solicitudAdminGuard.denyIfNotAdmin();
        if (denied != null) return denied;
        String motivo = body != null ? body.get("comentario") : null;
        // Marca RECHAZADO, guarda motivo y fecha (H-103) y libera el puesto de trial Emprendedor en una sola transacción.
        Empresa e = empresaAprobacionService.rechazar(id, motivo);
        if (e == null) return ResponseEntity.status(404).body(ResponseDTO.error("Empresa no encontrada"));
        if (auditoria != null) {
            String m = e.getMotivoRechazo();
            auditoria.registrarAccionAdmin(com.hotclick.service.AuditoriaAdminRegistroService.NEGOCIO_RECHAZADO,
                "EMPRESA", id, id, m == null || m.isBlank() ? "RECHAZADO" : "RECHAZADO: " + m);
        }
        String nombreNegocio = nombreNegocio(e);
        usuarioRepository.findByEmpresaIdConRoles(e.getId()).stream()
            .filter(u -> u.getRoles().stream().anyMatch(r -> "EMPRENDEDOR".equals(r.getNombreRol())))
            .findFirst()
            .ifPresent(u -> notificacionEmailService.enviarRechazoNegocio(
                u.getCorreo(), u.getNombre(), nombreNegocio, motivo));
        telegramNotificacionClienteService.notificarSolicitudRevision(
            e.getId(), "Negocio", nombreNegocio, motivo);
        return ResponseEntity.ok(ResponseDTO.success("Solicitud rechazada", null));
    }

    private static String nombreNegocio(Empresa e) {
        return e.getNombreComercial() != null ? e.getNombreComercial() : e.getNombreEmpresa();
    }
}
