package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.EquipoService;
import com.hotclick.service.ImpersonacionService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.auth.AdminDosPasosPolicy;
import com.hotclick.utils.Constants;
import com.hotclick.utils.CorreoEnmascarado;
import com.hotclick.utils.EmpresaNombre;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * D216: el ADMIN de plataforma, en una sesión de soporte en MODO ESCRITURA, invita a una persona al equipo de un negocio.
 *
 * <p>Ruta aparte a propósito: {@link EquipoController} sigue negando a soporte (QA3-012). Aquí el servidor impone todo
 * y no confía en el cliente: sesión de soporte en escritura con motivo, cuenta ADMIN real, política de 2FA del admin,
 * código fresco de la app de autenticación, y rol SIEMPRE {@code LECTOR} (Empleado solo lectura; se ignora cualquier
 * {@code rolEnEmpresa} del cuerpo). Respeta cupo del plan y topes diarios (los aplica {@link EquipoService#invitar}).
 * Deja fila de auditoría a nombre del admin real y avisa por correo al propietario. Nunca fija ni muestra contraseñas
 * ni enlaces: la persona los recibe en su correo y define la suya.
 */
@RestController
@RequestMapping("/api/empresa/equipo/soporte")
public class EquipoSoporteController {

    /** Único rol que soporte puede otorgar. */
    static final String ROL_SOPORTE = "LECTOR";
    static final String ACCION_AUDITORIA = "SOPORTE_INVITA_MIEMBRO";
    /** Segunda fila: lo que pasó de verdad con el intento (EMITIDA, NO_EMITIDA o ERROR). Nunca se muestra al admin. */
    static final String ACCION_AUDITORIA_RESULTADO = "SOPORTE_INVITA_RESULTADO";
    /** Texto único para rechazos por la persona invitada: no dice si es el propio admin, un admin o personal. */
    static final String MSG_NO_INVITABLE = "No se puede invitar a esa persona desde soporte";
    private static final Pattern NOMBRE_CON_ENLACE = Pattern.compile(
        "(?i)(://|www\\.|\\b[a-z0-9-]+\\.(?:com|net|org|cr|lat|io|co|me|app|xyz|info|ly|link|site|online|top)\\b)");
    private static final java.util.Set<String> ROLES_PLATAFORMA = java.util.Set.of(
        Constants.ROL_ADMIN, Constants.ROL_SUPPORT, Constants.ROL_FINANCE, Constants.ROL_TRUST);
    private static final int MAX_NOMBRE = 150;
    private static final int MAX_CORREO = 150;
    private static final int MAX_TELEFONO = 30;
    private static final Pattern FORMATO_CORREO = Pattern.compile("[^\\s@]++@[^\\s@.]++(?:\\.[^\\s@.]++)++");

    @Autowired private CompanyScope companyScope;
    @Autowired private EquipoService equipoService;
    @Autowired private TwoFactorService twoFactorService;
    @Autowired private AdminDosPasosPolicy adminDosPasosPolicy;
    @Autowired private AuditoriaAdminRegistroService auditoria;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private NotificacionEmailService notificacionEmailService;

    @PostMapping
    public ResponseEntity<ResponseDTO> invitar(@RequestBody Map<String, String> body) {
        if (!companyScope.isImpersonating()) {
            return denegar("Solo disponible para soporte de la plataforma");
        }
        if (!companyScope.isImpersonationWriteMode()) {
            return denegar("Modo solo lectura: habilitá el modo escritura con un motivo para invitar miembros");
        }
        Usuario admin = companyScope.getCurrentUser();
        if (admin == null || admin.getRoles() == null
                || admin.getRoles().stream().noneMatch(r -> Constants.ROL_ADMIN.equals(r.getNombreRol()))) {
            return denegar("Solo un administrador de la plataforma puede invitar desde soporte");
        }
        Long empresaId = companyScope.getCurrentEmpresaId();
        if (empresaId == null) {
            return denegar("Sin negocio en la sesión de soporte");
        }
        String motivo = companyScope.motivoEscrituraSoporte();
        if (motivo == null || motivo.strip().length() < ImpersonacionService.MOTIVO_ESCRITURA_MIN) {
            return denegar("La sesión de soporte no tiene motivo de escritura. Habilitá el modo escritura de nuevo");
        }
        if (adminDosPasosPolicy.exigeSegundoFactor(admin)) {
            return denegar("Volvé a iniciar sesión con verificación en dos pasos para usar esta acción");
        }
        // Reautenticación reciente: código fresco de la app de autenticación del admin (con protección contra repetición).
        if (!admin.hasTotpEnabled()) {
            return denegar("Activá la app de autenticación en tu cuenta para invitar desde soporte");
        }
        String codigo = body.get("codigo2fa");
        if (codigo == null || !twoFactorService.verifyCodeWithReplayProtection(admin, codigo)) {
            return denegar("El código de verificación no es válido. Probá con el código nuevo de tu app");
        }
        ResponseEntity<ResponseDTO> invalido = validar(body);
        if (invalido != null) return invalido;

        String nombre = body.get("nombre").trim();
        String correo = body.get("correo").strip().toLowerCase(Locale.ROOT);
        String telefono = body.get("telefono") == null || body.get("telefono").isBlank() ? "00000000" : body.get("telefono");
        String correoMasc = CorreoEnmascarado.enmascarar(correo);
        String sesion = companyScope.sesionSoporteActual();

        // No se da acceso persistente al propio admin ni a otras cuentas de plataforma (se compara sin mayúsculas/espacios).
        if (esCuentaDePlataforma(admin, correo)) {
            return denegar(MSG_NO_INVITABLE);
        }

        // Auditoría de intento primero y sin tragar errores: si no queda registro, no se invita.
        auditoria.registrar(ACCION_AUDITORIA, "EMPRESA", empresaId, empresaId,
            "Soporte intentó invitar a " + correoMasc + " como Empleado (solo lectura)"
                + (sesion != null ? " [sesión " + sesion + "]" : "") + ". Motivo: " + motivo.strip());

        boolean emitida;
        try {
            emitida = equipoService.invitar(empresaId, nombre, correo, telefono, ROL_SOPORTE, admin.getId());
        } catch (RuntimeException e) {
            auditoria.registrarAccionAdmin(ACCION_AUDITORIA_RESULTADO, "EMPRESA", empresaId, empresaId,
                "Resultado: ERROR (" + e.getClass().getSimpleName() + ") para " + correoMasc);
            throw e;
        }
        auditoria.registrarAccionAdmin(ACCION_AUDITORIA_RESULTADO, "EMPRESA", empresaId, empresaId,
            "Resultado: " + (emitida ? "EMITIDA" : "NO_EMITIDA") + " para " + correoMasc);
        // El dueño solo se entera de lo que de verdad pasó; la respuesta al admin es la misma en ambos casos.
        if (emitida) avisarAlDueno(empresaId, nombre, correoMasc);
        return ResponseEntity.ok(ResponseDTO.success(EquipoController.MSG_INVITACION_ENVIADA, null));
    }

    private boolean esCuentaDePlataforma(Usuario admin, String correoNorm) {
        String propio = admin.getCorreo() == null ? null : admin.getCorreo().strip().toLowerCase(Locale.ROOT);
        if (correoNorm.equals(propio)) return true;
        return usuarioRepository.findByCorreo(correoNorm)
            .map(u -> u.getRoles() != null
                && u.getRoles().stream().anyMatch(r -> ROLES_PLATAFORMA.contains(r.getNombreRol())))
            .orElse(false);
    }

    /** El aviso nunca tumba la invitación: ya quedó emitida y auditada. */
    private void avisarAlDueno(Long empresaId, String nombreInvitado, String correoMasc) {
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        String negocio = EmpresaNombre.mostrar(empresa, "tu negocio");
        miembroEmpresaRepository.findByEmpresaIdAndEstado(empresaId, 1).stream()
            .filter(m -> "PROPIETARIO".equals(m.getRolEnEmpresa()))
            .map(MiembroEmpresa::getUsuario)
            .filter(u -> u != null && u.getCorreo() != null)
            .findFirst()
            .ifPresent(dueno -> notificacionEmailService.enviarAvisoSoporteInvitoMiembro(
                dueno.getCorreo(), dueno.getNombre() != null ? dueno.getNombre() : "", negocio,
                nombreInvitado, correoMasc));
    }

    private static ResponseEntity<ResponseDTO> validar(Map<String, String> body) {
        String nombre = body.get("nombre");
        String correo = body.get("correo");
        if (nombre == null || nombre.isBlank()) return malo("El nombre es requerido");
        if (correo == null || correo.isBlank()) return malo("El correo es requerido");
        if (correo.trim().length() > MAX_CORREO || !FORMATO_CORREO.matcher(correo.trim()).matches()) {
            return malo("El correo no es válido");
        }
        if (nombre.trim().length() > MAX_NOMBRE) return malo("El nombre no puede superar 150 caracteres");
        if (NOMBRE_CON_ENLACE.matcher(nombre).find()) return malo("El nombre no puede incluir enlaces ni direcciones web");
        if (body.get("telefono") != null && body.get("telefono").length() > MAX_TELEFONO) {
            return malo("El teléfono no puede superar 30 caracteres");
        }
        return null;
    }

    private static ResponseEntity<ResponseDTO> malo(String m) {
        return ResponseEntity.badRequest().body(ResponseDTO.error(m));
    }

    private static ResponseEntity<ResponseDTO> denegar(String m) {
        return ResponseEntity.status(403).body(ResponseDTO.error(m));
    }
}
