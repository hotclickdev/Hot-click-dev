package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.security.SecurityEventType;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.SecurityAuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * «Sesiones abiertas» (Mi cuenta → Datos y seguridad): ver las propias y cerrar una. El usuario sale SIEMPRE del token.
 * Cerrar revoca el refresh token de ese equipo; su access token vigente vence solo en 15 minutos como máximo.
 */
@Service
public class MisSesionesHandler {

    private static final Logger log = LoggerFactory.getLogger(MisSesionesHandler.class);
    private static final String ENDPOINT = "/api/auth/refresh/sesiones";
    private static final String MSG_SOPORTE = "No disponible en una sesión de soporte";

    private final AuthSupport authSupport;
    private final RefreshTokenService refreshTokenService;
    private final SecurityAuditService securityAuditService;
    private final CompanyScope companyScope;

    public MisSesionesHandler(AuthSupport authSupport, RefreshTokenService refreshTokenService,
                              SecurityAuditService securityAuditService, CompanyScope companyScope) {
        this.authSupport = authSupport;
        this.refreshTokenService = refreshTokenService;
        this.securityAuditService = securityAuditService;
        this.companyScope = companyScope;
    }

    public ResponseEntity<ResponseDTO> listar(HttpServletRequest request) {
        if (companyScope.isImpersonating()) {
            return ResponseEntity.status(403).body(ResponseDTO.error(MSG_SOPORTE));
        }
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            return ResponseEntity.ok(ResponseDTO.success("OK",
                refreshTokenService.listarAbiertas(usuario, refreshTokenService.readCookie(request))));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        }
    }

    public ResponseEntity<ResponseDTO> cerrar(Long id, HttpServletRequest request) {
        if (companyScope.isImpersonating()) {
            return ResponseEntity.status(403).body(ResponseDTO.error(MSG_SOPORTE));
        }
        Usuario usuario;
        try {
            usuario = authSupport.usuarioFromRequest(request);
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        }
        if (!refreshTokenService.cerrarUna(usuario, id)) {
            // Misma respuesta para «no existe» y «no es tuya».
            return ResponseEntity.status(404).body(ResponseDTO.error("Esa sesión ya no está abierta"));
        }
        AuthAuditSupport.run(log, () -> securityAuditService.log(
            SecurityEventType.LOGOUT, SecurityEventSeverity.LOW,
            usuario.getId(), usuario.getCorreo(),
            securityAuditService.getIp(request), securityAuditService.getUa(request),
            ENDPOINT, Map.of("reason", RefreshTokenService.MOTIVO_CERRADA)));
        return ResponseEntity.ok(ResponseDTO.success("Sesión cerrada", null));
    }
}
