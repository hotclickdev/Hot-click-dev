package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.security.SecurityEventType;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SesionesUsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * «Cerrar sesión en todos los dispositivos» (Mi cuenta → Datos y seguridad). El usuario sale SIEMPRE del token de la
 * sesión, nunca del body. Revoca todos sus refresh tokens con motivo TODAS (reutiliza {@link SesionesUsuarioService},
 * que además marca {@code sesionesInvalidadasEn} para que los access tokens ya emitidos —incluido el de esta
 * pestaña— dejen de valer) y borra la cookie de este navegador.
 */
@Service
public class CerrarTodasSesionesHandler {

    private static final Logger log = LoggerFactory.getLogger(CerrarTodasSesionesHandler.class);
    public static final String ENDPOINT = "/api/auth/cerrar-todas-sesiones";

    private final AuthSupport authSupport;
    private final SesionesUsuarioService sesionesUsuarioService;
    private final RefreshTokenService refreshTokenService;
    private final SecurityAuditService securityAuditService;
    private final CompanyScope companyScope;

    public CerrarTodasSesionesHandler(AuthSupport authSupport,
                                      SesionesUsuarioService sesionesUsuarioService,
                                      RefreshTokenService refreshTokenService,
                                      SecurityAuditService securityAuditService,
                                      CompanyScope companyScope) {
        this.authSupport = authSupport;
        this.sesionesUsuarioService = sesionesUsuarioService;
        this.refreshTokenService = refreshTokenService;
        this.securityAuditService = securityAuditService;
        this.companyScope = companyScope;
    }

    public ResponseEntity<ResponseDTO> cerrarTodas(HttpServletRequest request, HttpServletResponse response) {
        // Una sesión de soporte no cierra las sesiones del titular.
        if (companyScope.isImpersonating()) {
            return ResponseEntity.status(403).body(ResponseDTO.error("No disponible en una sesión de soporte"));
        }
        Usuario usuario;
        try {
            usuario = authSupport.usuarioFromRequest(request);
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        }
        sesionesUsuarioService.cortarSesiones(usuario);
        refreshTokenService.clearCookie(response);
        AuthAuditSupport.run(log, () -> securityAuditService.log(
            SecurityEventType.LOGOUT, SecurityEventSeverity.LOW,
            usuario.getId(), usuario.getCorreo(),
            securityAuditService.getIp(request), securityAuditService.getUa(request),
            ENDPOINT, Map.of("reason", RefreshTokenService.MOTIVO_TODAS)));
        return ResponseEntity.noContent().build();
    }
}
