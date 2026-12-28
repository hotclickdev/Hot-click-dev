package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.ResultadoAltaCupo;
import com.hotclick.dto.UbicacionDespachoAlta;
import com.hotclick.service.AltaEmprendedorNotificador;
import com.hotclick.service.QaAltaPymeTestService;
import com.hotclick.service.QaAltaPymeTestVinculo;
import com.hotclick.service.BodegaDespachoInicialService;
import com.hotclick.service.CupoEmprendedorService;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.RolRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.ModeracionAdminAvisoService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.telegram.TelegramTexto;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

@Service
public class AuthNuevoNegocioHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthNuevoNegocioHandler.class);

    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;
    @Autowired private EmpresaRepository        empresaRepository;
    @Autowired private RolRepository            rolRepository;
    @Autowired private NotificacionEmailService notificacionEmailService;
    @Autowired private CupoEmprendedorService   cupoEmprendedorService;
    @Autowired private AltaEmprendedorNotificador altaEmprendedorNotificador;
    @Autowired private JwtUtil                  jwtUtil;
    @Autowired private RefreshTokenService      refreshTokenService;
    @Autowired private UsuarioService           usuarioService;
    @Autowired private AuthSupport              authSupport;
    @Autowired private AdminDosPasosPolicy      adminDosPasosPolicy;
    @Autowired private ModeracionAdminAvisoService moderacionAdminAvisoService;
    @Autowired private BodegaDespachoInicialService bodegaDespachoInicialService;
    @Autowired(required = false) private com.hotclick.service.onvo.cuenta.CuentaOnvoService cuentaOnvoService;
    @Autowired(required = false) private QaAltaPymeTestService qaAltaPymeTestService;

    @Transactional
    public ResponseEntity<?> nuevoNegocio(RegistroEmpresaDTO dto, HttpServletRequest request,
                                          jakarta.servlet.http.HttpServletResponse response) {
        try {
            Usuario currentUser = authSupport.usuarioFromRequest(request);
            // 2FA obligatorio para ADMIN (apagado por defecto): antes de crear nada, sin token ni refresh nuevos.
            var corte = adminDosPasosPolicy.cortarSiExige(currentUser, response, "nuevo-negocio");
            if (corte != null) return corte;
            if (miembroEmpresaRepository.countEmpresasByUsuarioId(currentUser.getId()) >= 20) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("Alcanzaste el límite de 20 negocios por cuenta"));
            }

            ResponseEntity<?> validacion = validarDto(dto);
            if (validacion != null) return validacion;
            Optional<UbicacionDespachoAlta> ubicacion = bodegaDespachoInicialService.normalizar(dto.ubicacionDespacho());

            AltaNegocio alta = crearEmpresa(dto);
            if (alta.empresa().getFiscalDeclaracionFecha() != null) alta.empresa().setFiscalDeclaracionPor(currentUser.getId());
            miembroEmpresaRepository.save(new MiembroEmpresa(currentUser, alta.empresa(), "PROPIETARIO"));
            asegurarRolEmprendedor(currentUser);
            ubicacion.ifPresent(u -> bodegaDespachoInicialService.crear(alta.empresa(), currentUser, u));

            notificacionEmailService.enviarBienvenidaEmprendedor(
                currentUser.getCorreo(), currentUser.getNombre(),
                alta.empresa().getNombreComercial(),
                "PENDIENTE_APROBACION".equals(alta.empresa().getEstadoEmpresa()));
            altaEmprendedorNotificador.notificar(
                alta.empresa().getNombreComercial(), alta.empresa().getCorreoEmpresa(),
                alta.cupo());

            return ResponseEntity.ok(ResponseDTO.success("Negocio creado exitosamente", buildAuthResponse(currentUser, alta.empresa())));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            log.error("[nuevo-negocio] {}", e.getClass().getSimpleName(), TelegramTexto.paraLog(e));
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al crear el negocio"));
        }
    }

    private ResponseEntity<?> validarDto(RegistroEmpresaDTO dto) {
        if (dto.getNombreEmpresa() == null || dto.getNombreEmpresa().isBlank()) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El nombre del negocio es requerido"));
        }
        if (dto.getCorreoEmpresa() == null || dto.getCorreoEmpresa().isBlank()) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El correo oficial del negocio es requerido"));
        }
        try {
            com.hotclick.service.fiscal.DeclaracionFiscal.exigir(dto.getSituacionFiscal(), dto.getAceptaDeclaracionFiscal());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
        String correoEmpresa = dto.getCorreoEmpresa().trim().toLowerCase(Locale.ROOT);
        if (empresaRepository.existsByCorreoEmpresa(correoEmpresa)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Ese correo de negocio ya está en uso"));
        }
        return null;
    }

    private AltaNegocio crearEmpresa(RegistroEmpresaDTO dto) {
        String slug = authSupport.slugify(dto.getNombreEmpresa());
        int i = 2;
        String base = slug;
        while (empresaRepository.existsBySlug(slug)) { slug = base + "-" + i++; }

        String correoEmpresa = dto.getCorreoEmpresa().trim().toLowerCase(Locale.ROOT);
        Empresa empresa = new Empresa();
        empresa.setNombreEmpresa(dto.getNombreEmpresa().trim());
        empresa.setNombreComercial(dto.getNombreComercial() != null && !dto.getNombreComercial().isBlank()
            ? dto.getNombreComercial().trim() : dto.getNombreEmpresa().trim());
        empresa.setSlug(slug);
        empresa.setCorreoEmpresa(correoEmpresa);
        empresa.setTelefonoEmpresa(dto.getTelefonoEmpresa());
        var situacionFiscal = com.hotclick.service.fiscal.SituacionFiscal.desde(dto.getSituacionFiscal());
        if (situacionFiscal.isPresent()) {
            empresa.setSituacionFiscal(situacionFiscal.get().name());
            empresa.setFechaSituacionFiscal(LocalDateTime.now(Constants.ZONA_CR));
            if (situacionFiscal.get() != com.hotclick.service.fiscal.SituacionFiscal.NO_INSCRITO) {
                empresa.setFiscalDeclaracionFecha(LocalDateTime.now(Constants.ZONA_CR));
            }
        }
        ResultadoAltaCupo cupo = cupoEmprendedorService.aplicarAlta(empresa, correoEmpresa);
        empresa.setEstadoEmpresa("PENDIENTE_APROBACION");
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa.setEstado(Constants.ESTADO_ACTIVO);
        Empresa guardada = empresaRepository.save(empresa);
        QaAltaPymeTestVinculo.ligar(cupo, guardada, qaAltaPymeTestService);
        if (cuentaOnvoService != null) cuentaOnvoService.alRegistrarEmpresa(guardada);
        moderacionAdminAvisoService.avisarEmpresaPendiente(
            guardada.getId(),
            guardada.getNombreComercial() != null ? guardada.getNombreComercial() : guardada.getNombreEmpresa());
        return new AltaNegocio(guardada, cupo);
    }

    private record AltaNegocio(Empresa empresa, ResultadoAltaCupo cupo) {}

    private void asegurarRolEmprendedor(Usuario currentUser) {
        boolean tieneRol = currentUser.getRoles().stream()
            .anyMatch(r -> Constants.ROL_EMPRENDEDOR.equals(r.getNombreRol()));
        if (!tieneRol) {
            rolRepository.findByNombreRol(Constants.ROL_EMPRENDEDOR)
                .ifPresent(r -> { currentUser.getRoles().add(r); usuarioService.guardar(currentUser); });
        }
    }

    private AuthResponse buildAuthResponse(Usuario currentUser, Empresa empresa) {
        String rol         = Constants.ROL_EMPRENDEDOR;
        String accessToken = jwtUtil.generateToken(currentUser.getCorreo(), currentUser.getId(), rol, empresa.getId(), empresa.getSlug());
        refreshTokenService.crear(currentUser);
        String nombre      = currentUser.getNombre() != null ? currentUser.getNombre() : currentUser.getCorreo().split("@")[0];
        AuthResponse resp  = new AuthResponse(accessToken, null, currentUser.getId(), currentUser.getCorreo(), rol, nombre);
        resp.setEmpresaId(empresa.getId());
        resp.setEmpresaSlug(empresa.getSlug());
        resp.setEmpresaNombre(empresa.getNombreEmpresa());
        return resp;
    }
}
