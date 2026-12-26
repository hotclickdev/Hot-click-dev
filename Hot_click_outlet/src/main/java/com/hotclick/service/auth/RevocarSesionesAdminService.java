package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.PlatformStaff;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * R2: paso manual al encender el 2FA obligatorio. Las sesiones ADMIN emitidas antes (hasta 30 días de refresh) pudieron
 * abrirse solo con el código por correo y se seguirían renovando. Corta las de todas las cuentas ADMIN y staff,
 * incluida la de quien lo pide: todas vuelven a entrar con su app o su llave.
 *
 * <p>Nunca corre sola: la pide un ADMIN y, con el interruptor apagado, responde 409 sin tocar nada.
 */
@Service
public class RevocarSesionesAdminService {

    private static final Logger log = LoggerFactory.getLogger(RevocarSesionesAdminService.class);

    static final String MSG_APAGADO =
        "La verificación en dos pasos obligatoria está apagada. Encendela antes de cerrar las sesiones de administración.";

    private final AdminDosPasosPolicy politica;
    private final UsuarioRepository usuarioRepository;
    private final SesionesUsuarioService sesionesUsuarioService;
    private final RefreshTokenService refreshTokenService;
    private final AuditoriaAdminRegistroService auditoria;

    public RevocarSesionesAdminService(AdminDosPasosPolicy politica,
                                       UsuarioRepository usuarioRepository,
                                       SesionesUsuarioService sesionesUsuarioService,
                                       RefreshTokenService refreshTokenService,
                                       AuditoriaAdminRegistroService auditoria) {
        this.politica = politica;
        this.usuarioRepository = usuarioRepository;
        this.sesionesUsuarioService = sesionesUsuarioService;
        this.refreshTokenService = refreshTokenService;
        this.auditoria = auditoria;
    }

    /** Mismo conjunto que {@link ClerkSyncService#cuentaElevada} trata como ADMIN. */
    private static Set<String> rolesAlcanzados() {
        Set<String> roles = new HashSet<>(PlatformStaff.ROLES);
        roles.add(Constants.ROL_ADMIN);
        return roles;
    }

    /**
     * Cada cuenta va en su propia transacción: si una falla, las demás quedan cortadas igual y la respuesta (500) dice
     * cuántas faltan. Se puede repetir sin efectos extra.
     */
    public ResponseEntity<ResponseDTO> revocar(HttpServletResponse response) {
        if (!politica.encendida()) {
            return ResponseEntity.status(409).body(ResponseDTO.error(MSG_APAGADO));
        }
        List<Usuario> cuentas = usuarioRepository.findConAlgunRol(rolesAlcanzados());
        int fallidas = 0;
        for (Usuario cuenta : cuentas) {
            try {
                sesionesUsuarioService.cortarSesionesSoloMarca(cuenta);
            } catch (RuntimeException e) {
                fallidas++;
                log.error("[admin-2fa] no se pudieron cortar las sesiones userId={}: {}", cuenta.getId(), e.getClass().getSimpleName());
            }
        }
        int revocadas = cuentas.size() - fallidas;
        log.info("[admin-2fa] sesiones de administración cortadas: {} cuentas, {} fallidas", revocadas, fallidas);
        auditoria.registrarAccionAdmin(AuditoriaAdminRegistroService.SESIONES_ADMIN_REVOCADAS, "USUARIO", null, null,
            "cuentas revocadas " + revocadas + ", fallidas " + fallidas);
        if (fallidas > 0) {
            return ResponseEntity.status(500).body(ResponseDTO.error(
                "Quedaron " + fallidas + " cuentas sin cerrar. Volvé a entrar y repetí la acción."));
        }
        refreshTokenService.clearCookie(response);
        return ResponseEntity.ok(ResponseDTO.success(
            "Se cerraron las sesiones de administración. Volvé a entrar con tu segundo factor.", Map.of("cuentas", revocadas)));
    }
}
