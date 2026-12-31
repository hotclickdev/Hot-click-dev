package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.RegisterRequest;
import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.UpgradeEmprendedorDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.legal.MayoriaEdad;
import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.EmprendedorRegistroService;
import com.hotclick.service.OtpService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.TelegramService;
import com.hotclick.service.TurnstileService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.telegram.TelegramTexto;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class AuthRegistrationService {

    /** QA7-R1: la cuenta queda PENDIENTE y el login exige verificar el correo; no hay revisión manual. */
    static final String MENSAJE_REGISTRO_PENDIENTE =
        "Cuenta creada. Verificá tu correo para activarla antes de iniciar sesión.";

    private static final Logger log = LoggerFactory.getLogger(AuthRegistrationService.class);

    @Autowired private UsuarioService               usuarioService;
    @Autowired private UsuarioRepository            usuarioRepository;
    @Autowired private PasswordEncoder              passwordEncoder;
    @Autowired private EmprendedorRegistroService   emprendedorRegistroService;
    @Autowired private OtpService                   otpService;
    @Autowired private TelegramService              telegramService;
    @Autowired private AuthSupport                  authSupport;
    @Autowired private AuthRegistroEmpresaHandler   registroEmpresaHandler;
    @Autowired private AuthNuevoNegocioHandler      nuevoNegocioHandler;
    @Autowired private TurnstileService             turnstileService;
    @Autowired private SecurityAuditService         securityAuditService;
    @Autowired private AdminDosPasosPolicy          adminDosPasosPolicy;

    public ResponseEntity<ResponseDTO> register(RegisterRequest req, HttpServletRequest httpRequest) {
        if (!turnstileService.verify(req.getTurnstileToken(), securityAuditService.getIp(httpRequest))) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Verificación anti-bot fallida. Intentá de nuevo."));
        }
        String faltaEnClave = AuthSupport.faltantePoliticaContrasena(req.getContrasena());
        if (faltaEnClave != null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(faltaEnClave));
        }
        try {
            MayoriaEdad.exigir(req.getDeclaraMayoriaEdad());
            Usuario usuario = new Usuario();
            usuario.setNombre(req.getNombre().trim());
            usuario.setApellidoPaterno(""); // P1-04: la columna es NOT NULL; antes daba 500 con el SQL
            usuario.setCorreo(com.hotclick.utils.CorreoNormalizer.normalizar(req.getCorreo()));
            usuario.setIdentificacion(identificacionInterna()); // E2E-REG-01: columna NOT NULL, el registro no la pide
            usuario.setContrasenaHash(passwordEncoder.encode(req.getContrasena()));
            // E2E-REG-01: telefono también es NOT NULL (V1) y el registro no lo pide → "" como apellidoPaterno
            usuario.setTelefono(req.getTelefono() != null ? req.getTelefono().trim() : "");
            Usuario nuevo = usuarioService.registrarSolicitud(usuario);
            // Ley 8968: el chat ops no recibe nombre, correo ni teléfono; el detalle se ve en el panel.
            telegramService.enviar("👤 *Nuevo registro pendiente de aprobación*");
            enviarCodigoVerificacion(nuevo);
            return ResponseEntity.ok(ResponseDTO.success(
                MENSAJE_REGISTRO_PENDIENTE, nuevo));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(mensajeSeguro(e, "No se pudo completar el registro. Revisá los datos e intentá de nuevo.")));
        }
    }

    /**
     * O7 (QA final 23-nov): la respuesta promete «Verificá tu correo», así que se emite el OTP de registro.
     * Si el envío falla, la cuenta ya existe: no se revierte; la persona puede pedir otro con /auth/reenviar-verificacion.
     */
    private void enviarCodigoVerificacion(Usuario nuevo) {
        try {
            otpService.enviarOtp(nuevo, Constants.OTP_TIPO_REGISTRO);
        } catch (Exception e) {
            log.warn("[register] no se pudo enviar el código de verificación: {}", e.getClass().getSimpleName());
        }
    }

    /**
     * Upgrades an authenticated USUARIO_FINAL to EMPRENDEDOR by registering their business.
     * Used after social login (Clerk) when the user wants to sell on HOTCLICK.
     */
    public ResponseEntity<ResponseDTO> upgradeEmprendedor(UpgradeEmprendedorDTO dto, HttpServletRequest request,
                                                          jakarta.servlet.http.HttpServletResponse response) {
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            // 2FA obligatorio para ADMIN (apagado por defecto): antes de tocar nada, sin token ADMIN por esta vía.
            var corte = adminDosPasosPolicy.cortarSiExige(usuario, response, "upgrade-emprendedor");
            if (corte != null) return corte;
            Usuario upgraded = emprendedorRegistroService.upgradeExistingUser(
                usuario,
                dto.getNombreEmpresa(),
                dto.getNombreComercial(),
                dto.getTelefonoEmpresa(),
                dto.getCorreoEmpresa(),
                dto.getCedulaJuridica(),
                dto.getInscritoHacienda(),
                dto.getRegimenTributario(),
                dto.getNombreHacienda(),
                dto.ubicacionDespacho()
            );
            upgraded = usuarioRepository.findByCorreo(upgraded.getCorreo())
                .orElse(upgraded);
            AuthResponse resp = authSupport.buildAuthResponse(upgraded);
            return ResponseEntity.ok(ResponseDTO.success("Negocio registrado exitosamente", resp));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.error("[upgrade-emprendedor] {}", e.getClass().getSimpleName(), TelegramTexto.paraLog(e));
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al registrar el negocio"));
        }
    }

    public ResponseEntity<ResponseDTO> registroEmpresa(RegistroEmpresaDTO dto, HttpServletRequest httpRequest) {
        return registroEmpresaHandler.registroEmpresa(dto, httpRequest);
    }

    public ResponseEntity<ResponseDTO> reenviarCodigoNegocio(HttpServletRequest request) {
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            otpService.enviarOtp(usuario, Constants.OTP_TIPO_REGISTRO);
            return ResponseEntity.ok(ResponseDTO.success("Código reenviado a " + usuario.getCorreo(), null));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.error("[reenviar-codigo-negocio] {}", e.getClass().getSimpleName(), TelegramTexto.paraLog(e));
            return ResponseEntity.badRequest().body(ResponseDTO.error(mensajeSeguro(e, "Error al reenviar el código")));
        }
    }

    public ResponseEntity<ResponseDTO> verificarCorreoNegocio(Map<String, String> body) {
        String correo = body.get("correo");
        String codigo = body.get("codigo");
        if (correo == null || codigo == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Correo y código son requeridos"));
        }
        try {
            Usuario usuario = usuarioService.buscarPorCorreo(correo.trim().toLowerCase(java.util.Locale.ROOT))
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
            CodigoOtp otp = otpService.verificarOtp(usuario, Constants.OTP_TIPO_REGISTRO, codigo.trim());
            otpService.marcarUsado(otp);
            usuario.setCorreoVerificado(true);
            usuarioRepository.save(usuario);
            return ResponseEntity.ok(ResponseDTO.success("Correo verificado correctamente", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(mensajeSeguro(e, "No se pudo verificar el correo")));
        }
    }

    public ResponseEntity<?> nuevoNegocio(RegistroEmpresaDTO dto, HttpServletRequest request,
                                          jakarta.servlet.http.HttpServletResponse response) {
        return nuevoNegocioHandler.nuevoNegocio(dto, request, response);
    }

    /**
     * P1-04: al cliente solo llegan mensajes de reglas de negocio; errores de base de datos, SQL o
     * constraints se registran en el log y el cliente recibe un texto genérico.
     */
    static String mensajeSeguro(Exception e, String generico) {
        boolean deNegocio = e instanceof IllegalArgumentException || e instanceof IllegalStateException
            || e.getClass().getName().startsWith("com.hotclick.");
        String msg = e.getMessage();
        if (!deNegocio || msg == null || msg.isBlank()) {
            if (!deNegocio) log.warn("[auth-registro] error técnico ocultado al cliente: {}", e.getClass().getName());
            return generico;
        }
        return msg;
    }

    /** E2E-REG-01: identificación interna única (≤20) para registro local; mismo patrón que Clerk/EMP-. */
    static String identificacionInterna() {
        return "REG-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
