package com.hotclick.service;

import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.ResultadoAltaCupo;
import com.hotclick.dto.UbicacionDespachoAlta;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class EmprendedorRegistroService {

    @Autowired private EmpresaRepository        empresaRepository;
    @Autowired private UsuarioRepository        usuarioRepository;
    @Autowired private RolRepository            rolRepository;
    @Autowired private PasswordEncoder          passwordEncoder;
    @Autowired private NotificacionEmailService notificacionEmailService;
    @Autowired private CupoEmprendedorService   cupoEmprendedorService;
    @Autowired private AltaEmprendedorNotificador altaEmprendedorNotificador;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;
    @Autowired private InputSanitizer           sanitizer;
    @Autowired private ModeracionAdminAvisoService moderacionAdminAvisoService;
    @Autowired private BodegaDespachoInicialService bodegaDespachoInicialService;
    @Autowired(required = false) private com.hotclick.service.onvo.cuenta.CuentaOnvoService cuentaOnvoService;
    @Autowired(required = false) private QaAltaPymeTestService qaAltaPymeTestService;

    @Transactional
    public Usuario registrar(RegistroEmpresaDTO dto) {
        // Sanitizar entradas con jsoup para prevenir XSS
        if (dto.getNombreEmpresa()   != null) dto.setNombreEmpresa(sanitizer.cleanWithLimit(dto.getNombreEmpresa(), 150));
        if (dto.getNombreComercial() != null) dto.setNombreComercial(sanitizer.cleanWithLimit(dto.getNombreComercial(), 150));
        if (dto.getNombreAdmin()     != null) dto.setNombreAdmin(sanitizer.cleanWithLimit(dto.getNombreAdmin(), 100));

        // Validaciones básicas
        if (dto.getNombreEmpresa() == null || dto.getNombreEmpresa().isBlank())
            throw new IllegalArgumentException("El nombre de la empresa es requerido");
        if (dto.getCorreoAdmin() == null || dto.getCorreoAdmin().isBlank())
            throw new IllegalArgumentException("El correo del administrador es requerido");
        if (!com.hotclick.service.auth.AuthSupport.cumplePoliticaContrasena(dto.getPasswordAdmin()))
            throw new IllegalArgumentException(com.hotclick.service.auth.AuthSupport.MENSAJE_POLITICA_CONTRASENA);

        // Correo del admin ya registrado
        if (usuarioRepository.existsByCorreo(dto.getCorreoAdmin().trim().toLowerCase(java.util.Locale.ROOT)))
            throw new com.hotclick.exception.CorreoYaRegistradoException();

        // Declaración jurada: obligatoria si declara estar inscrito (antes de crear nada).
        com.hotclick.service.fiscal.DeclaracionFiscal.exigir(dto.getSituacionFiscal(), dto.getAceptaDeclaracionFiscal());

        // Generar slug si no viene
        String slug = dto.getSlug() != null && !dto.getSlug().isBlank()
            ? slugify(dto.getSlug())
            : slugify(dto.getNombreEmpresa());
        slug = uniqueSlug(slug);

        // Correo empresa (puede ser igual al admin si no se especifica)
        String correoEmpresa = dto.getCorreoEmpresa() != null && !dto.getCorreoEmpresa().isBlank()
            ? dto.getCorreoEmpresa().trim().toLowerCase(java.util.Locale.ROOT)
            : dto.getCorreoAdmin().trim().toLowerCase(java.util.Locale.ROOT);
        if (empresaRepository.existsByCorreoEmpresa(correoEmpresa))
            throw new IllegalArgumentException("Ya existe una empresa registrada con ese correo");

        Optional<UbicacionDespachoAlta> ubicacion = bodegaDespachoInicialService.normalizar(dto.ubicacionDespacho());

        // 1. Crear empresa
        Empresa empresa = new Empresa();
        empresa.setNombreEmpresa(dto.getNombreEmpresa().trim());
        empresa.setNombreComercial(
            dto.getNombreComercial() != null && !dto.getNombreComercial().isBlank()
                ? dto.getNombreComercial().trim()
                : dto.getNombreEmpresa().trim()
        );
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
        ResultadoAltaCupo alta = cupoEmprendedorService.aplicarAlta(empresa, correoEmpresa, dto.getPlan());
        empresa.setEstadoEmpresa("PENDIENTE_APROBACION");
        empresa.setVisibilidadPublica(false);
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa.setEstado(Constants.ESTADO_ACTIVO);
        empresa = empresaRepository.save(empresa);
        QaAltaPymeTestVinculo.ligar(alta, empresa, qaAltaPymeTestService);
        if (cuentaOnvoService != null) cuentaOnvoService.alRegistrarEmpresa(empresa);
        moderacionAdminAvisoService.avisarEmpresaPendiente(
            empresa.getId(),
            empresa.getNombreComercial() != null ? empresa.getNombreComercial() : empresa.getNombreEmpresa());

        // 2. Crear usuario EMPRENDEDOR
        Usuario usuario = new Usuario();
        String nombreCompleto = dto.getNombreAdmin() != null && !dto.getNombreAdmin().isBlank()
            ? dto.getNombreAdmin().trim()
            : dto.getCorreoAdmin().split("@")[0];
        String[] partes = nombreCompleto.split("\\s+", 2);
        usuario.setNombre(partes[0]);
        usuario.setApellidoPaterno(partes.length > 1 ? partes[1] : "-"); // columna NOT NULL: guion, no un apellido inventado
        usuario.setIdentificacion("EMP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        usuario.setCorreo(dto.getCorreoAdmin().trim().toLowerCase(java.util.Locale.ROOT));
        usuario.setContrasenaHash(passwordEncoder.encode(dto.getPasswordAdmin()));
        usuario.setTelefono(dto.getTelefonoAdmin() != null ? dto.getTelefonoAdmin() : "00000000");
        usuario.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        usuario.setEstado(Constants.ESTADO_ACTIVO);
        usuario.setIntentosFallidos(0);
        usuario.setEmpresa(empresa);
        usuario.setCorreoVerificado(false);

        var rolEmprendedor = rolRepository.findByNombreRol(Constants.ROL_EMPRENDEDOR)
            .orElseThrow(() -> new RecursoNoEncontradoException("Rol EMPRENDEDOR no configurado en la base de datos"));
        usuario.getRoles().add(rolEmprendedor);

        Usuario saved = usuarioRepository.save(usuario);
        // Declaración jurada: queda el id de quien la aceptó (el administrador recién creado).
        if (empresa.getFiscalDeclaracionFecha() != null) empresa.setFiscalDeclaracionPor(saved.getId());

        // Recargar con empresa inicializada para evitar LazyInitializationException
        // cuando buildAuthResponse accede a empresa.getSlug() fuera de la transacción
        saved = usuarioRepository.findById(saved.getId()).orElse(saved);
        if (saved.getEmpresa() != null) {
            saved.getEmpresa().getId();
            saved.getEmpresa().getSlug();
            saved.getEmpresa().getNombreEmpresa();
        }

        // Registrar membresía en junction table (PROPIETARIO del negocio)
        MiembroEmpresa miembro = new MiembroEmpresa(saved, saved.getEmpresa(), "PROPIETARIO");
        miembroEmpresaRepository.save(miembro);

        Usuario propietario = saved;
        Empresa empresaCreada = empresa;
        ubicacion.ifPresent(u -> bodegaDespachoInicialService.crear(empresaCreada, propietario, u));

        String nombreComercial = empresa.getNombreComercial() != null
            ? empresa.getNombreComercial() : empresa.getNombreEmpresa();
        notificacionEmailService.enviarBienvenidaEmprendedor(
            saved.getCorreo(),
            saved.getNombre(),
            nombreComercial,
            "PENDIENTE_APROBACION".equals(empresa.getEstadoEmpresa())
        );
        altaEmprendedorNotificador.notificar(nombreComercial, empresa.getCorreoEmpresa(), alta);

        return saved;
    }

    /**
     * Upgrades an existing USUARIO_FINAL to EMPRENDEDOR by creating their empresa.
     * Used when a user authenticated via social login (Clerk) wants to register a business.
     */
    @Transactional
    public Usuario upgradeExistingUser(Usuario usuario, String nombreEmpresa,
                                        String nombreComercial, String telefonoEmpresa,
                                        String correoEmpresa,
                                        String cedulaJuridica, Boolean inscritoHacienda,
                                        String regimenTributario, String nombreHacienda,
                                        UbicacionDespachoAlta ubicacionDespacho) {
        // Llega detached desde el request (open-in-view=false): sin recargar, getRoles() es lazy y falla.
        usuario = usuarioRepository.findById(usuario.getId()).orElse(usuario);
        if (usuario.getEmpresa() != null) {
            throw new IllegalArgumentException("Este usuario ya tiene un negocio registrado");
        }

        String nombre = sanitizer.cleanWithLimit(nombreEmpresa, 150);
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre del negocio es requerido");
        }
        Optional<UbicacionDespachoAlta> ubicacion = bodegaDespachoInicialService.normalizar(ubicacionDespacho);

        String slug     = uniqueSlug(slugify(nombre));
        String correoEmp = (correoEmpresa != null && !correoEmpresa.isBlank())
            ? correoEmpresa.trim().toLowerCase(java.util.Locale.ROOT)
            : usuario.getCorreo();

        // 1. Crear empresa
        Empresa empresa = new Empresa();
        empresa.setNombreEmpresa(nombre);
        empresa.setNombreComercial(
            (nombreComercial != null && !nombreComercial.isBlank())
                ? sanitizer.cleanWithLimit(nombreComercial.trim(), 150) : nombre);
        empresa.setSlug(slug);
        empresa.setCorreoEmpresa(correoEmp);
        empresa.setTelefonoEmpresa(telefonoEmpresa);
        ResultadoAltaCupo alta = cupoEmprendedorService.aplicarAlta(empresa, correoEmp);
        empresa.setEstadoEmpresa("PENDIENTE_APROBACION");
        empresa.setVisibilidadPublica(false);
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa.setEstado(Constants.ESTADO_ACTIVO);
        if (cedulaJuridica != null && !cedulaJuridica.isBlank()) {
            empresa.setCedulaJuridica(cedulaJuridica.trim());
            empresa.setInscritoHacienda(Boolean.TRUE.equals(inscritoHacienda));
            empresa.setRegimenTributario(regimenTributario);
            empresa.setNombreHacienda(nombreHacienda);
            if (Boolean.TRUE.equals(inscritoHacienda)) {
                empresa.setFechaVerificacionHacienda(LocalDateTime.now(Constants.ZONA_CR));
            }
        }
        empresa = empresaRepository.save(empresa);
        QaAltaPymeTestVinculo.ligar(alta, empresa, qaAltaPymeTestService);
        if (cuentaOnvoService != null) cuentaOnvoService.alRegistrarEmpresa(empresa);
        moderacionAdminAvisoService.avisarEmpresaPendiente(
            empresa.getId(),
            empresa.getNombreComercial() != null ? empresa.getNombreComercial() : empresa.getNombreEmpresa());

        // 2. Cambiar rol a EMPRENDEDOR
        var rolEmprendedor = rolRepository.findByNombreRol(Constants.ROL_EMPRENDEDOR)
            .orElseThrow(() -> new RecursoNoEncontradoException("Rol EMPRENDEDOR no configurado"));
        usuario.getRoles().removeIf(r -> "USUARIO_FINAL".equals(r.getNombreRol()));
        if (usuario.getRoles().stream().noneMatch(r -> Constants.ROL_EMPRENDEDOR.equals(r.getNombreRol()))) {
            usuario.getRoles().add(rolEmprendedor);
        }
        usuario.setEmpresa(empresa);
        Usuario saved = usuarioRepository.save(usuario);

        // 3. Registrar membresía
        MiembroEmpresa miembro = new MiembroEmpresa(saved, empresa, "PROPIETARIO");
        miembroEmpresaRepository.save(miembro);

        Usuario propietario = saved;
        Empresa empresaCreada = empresa;
        ubicacion.ifPresent(u -> bodegaDespachoInicialService.crear(empresaCreada, propietario, u));

        // Recargar para evitar LazyInitializationException
        saved = usuarioRepository.findById(saved.getId()).orElse(saved);
        if (saved.getEmpresa() != null) {
            saved.getEmpresa().getId();
            saved.getEmpresa().getSlug();
            saved.getEmpresa().getNombreEmpresa();
        }

        notificacionEmailService.enviarBienvenidaEmprendedor(
            saved.getCorreo(), saved.getNombre(),
            empresa.getNombreComercial(),
            "PENDIENTE_APROBACION".equals(empresa.getEstadoEmpresa()));
        altaEmprendedorNotificador.notificar(
            empresa.getNombreComercial(), empresa.getCorreoEmpresa(), alta);

        return saved;
    }

    private String slugify(String text) {
        String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT).trim(), Normalizer.Form.NFD);
        return normalized.replaceAll("[^\\p{ASCII}]", "")
                         .replaceAll("[^a-z0-9\\s-]", "")
                         .replaceAll("\\s+", "-")
                         .replaceAll("-{2,}", "-")
                         .replaceAll("(^-)|(-$)", "");
    }

    private String uniqueSlug(String base) {
        if (!empresaRepository.existsBySlug(base)) return base;
        int i = 2;
        while (empresaRepository.existsBySlug(base + "-" + i)) i++;
        return base + "-" + i;
    }
}
