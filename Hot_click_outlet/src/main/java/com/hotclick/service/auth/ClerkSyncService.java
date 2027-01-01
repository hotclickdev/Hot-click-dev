package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.legal.MayoriaEdad;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import com.hotclick.utils.CorreoEnmascarado;
import com.hotclick.utils.CorreoNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
public class ClerkSyncService {

    private static final Logger log = LoggerFactory.getLogger(ClerkSyncService.class);

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private RolRepository rolRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private AuthSupport authSupport;

    /** P1-01: la cuenta ya está vinculada a otro usuario de Clerk; nunca se re-vincula. */
    public static class ClerkVinculoConflictoException extends RuntimeException
        implements com.hotclick.exception.MensajePublicoSeguro {
        public ClerkVinculoConflictoException(String msg) { super(msg); }
    }

    /**
     * @param email correo VERIFICADO tomado del token de Clerk (nunca del body).
     */
    public AuthResponse sync(String clerkUserId, String email,
                             String nombre, String apellido, String fotoUrl, boolean declaraMayoriaEdad) {
        email = CorreoNormalizer.normalizar(email); // MED-5: igual que el registro y el login
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Correo verificado requerido");
        }
        Usuario usuario = resolveUser(clerkUserId, email, nombre, apellido, fotoUrl, declaraMayoriaEdad);
        authSupport.exigirCuentaActiva(usuario); // antes de tocar ultimoAcceso: una cuenta no activa no entra
        usuarioRepository.updateUltimoAcceso(usuario.getId(), LocalDateTime.now(Constants.ZONA_CR));
        usuario = usuarioRepository.findByCorreo(usuario.getCorreo())
            .orElseThrow(() -> new IllegalStateException("Error al cargar usuario tras sync"));
        String elevada = cuentaElevada(usuario);
        if (elevada != null) {
            // Google da identidad, nunca privilegios: la cuenta elevada entra como comprador y para administrar
            // tiene que entrar con su contraseña (y 2FA). Vale también si el clerkId ya estaba vinculado.
            log.info("[clerk-sync] Cuenta elevada ({}) entra como comprador: {} ({})",
                elevada, CorreoEnmascarado.enmascarar(email), clerkUserId);
            return authSupport.buildAuthResponseComprador(usuario, elevada);
        }
        AuthResponse resp = authSupport.buildAuthResponse(usuario);
        log.info("[clerk-sync] Login social exitoso: {} ({})", CorreoEnmascarado.enmascarar(email), clerkUserId);
        return resp;
    }

    public static final String ELEVADA_ADMIN = "ADMIN";
    public static final String ELEVADA_NEGOCIO = "NEGOCIO";

    /**
     * ADMIN o staff de plataforma: siempre ADMIN. Dueño de negocio (EMPRENDEDOR) sin correo verificado en HotClick o
     * con verificación en dos pasos: NEGOCIO (entrar con Google se saltaría esa verificación). Cualquier otro: null,
     * entra con su sesión normal (incluido el dueño con correo verificado y sin 2FA, decisión del 2026-12-13).
     */
    static String cuentaElevada(Usuario u) {
        java.util.List<String> roles = u.getRoles().stream().map(Rol::getNombreRol).toList();
        if (roles.contains(Constants.ROL_ADMIN) || roles.stream().anyMatch(com.hotclick.security.PlatformStaff::esStaff)) {
            return ELEVADA_ADMIN;
        }
        if (roles.contains(Constants.ROL_EMPRENDEDOR)) {
            boolean correoVerificado = Boolean.TRUE.equals(u.getCorreoVerificado());
            boolean conDosPasos = Boolean.TRUE.equals(u.getTwoFactorEnabled());
            if (!correoVerificado || conDosPasos) return ELEVADA_NEGOCIO;
        }
        return null;
    }

    private Usuario resolveUser(String clerkUserId, String email,
                                 String nombre, String apellido, String fotoUrl,
                                 boolean declaraMayoriaEdad) {
        Optional<Usuario> byClerk = usuarioRepository.findByClerkUserId(clerkUserId);
        if (byClerk.isPresent()) {
            Usuario u = exigirActiva(byClerk.get());
            if (u.getCorreo() != null && !u.getCorreo().equalsIgnoreCase(email)) {
                log.warn("[clerk-sync] clerkId={} ya vinculado a otra cuenta (id={}); correo del token distinto",
                    clerkUserId, u.getId());
            }
            return u;
        }
        // BAJO correo-normalizado: una cuenta antigua guardada con mayúsculas se vincula (la más antigua) en vez de
        // crear un duplicado que además chocaría con el índice único lower(correo) de V214.
        // Seguridad #469: primero las cuentas no eliminadas (estado != 3), luego el id más bajo; una eliminada más
        // vieja no puede tapar a la activa. Si todas están eliminadas, se toma la más vieja y exigirActiva la rechaza.
        // Se recarga por su correo exacto: findByCorreo trae los roles (findAll... no, y daría LazyInitialization).
        Optional<Usuario> byEmail = masAntiguaIgnorandoMayusculas(email)
            .map(u -> usuarioRepository.findByCorreo(u.getCorreo()).orElse(u))
            .or(() -> usuarioRepository.findByCorreo(email));
        if (byEmail.isPresent()) {
            return vincularCuentaExistente(exigirActiva(byEmail.get()), clerkUserId, email, fotoUrl);
        }
        MayoriaEdad.exigir(declaraMayoriaEdad);
        return createOAuthUser(clerkUserId, email, nombre, apellido, fotoUrl);
    }

    private Optional<Usuario> masAntiguaIgnorandoMayusculas(String email) {
        java.util.List<Usuario> variantes = usuarioRepository.findAllByCorreoIgnoreCase(email);
        if (variantes == null) return Optional.empty();
        java.util.Comparator<Usuario> porId = java.util.Comparator.comparing(Usuario::getId);
        Optional<Usuario> activa = variantes.stream()
            .filter(u -> u.getId() != null)
            .filter(u -> !Integer.valueOf(Constants.ESTADO_ELIMINADO).equals(u.getEstado()))
            .min(porId);
        return activa.or(() -> variantes.stream().filter(u -> u.getId() != null).min(porId));
    }

    /**
     * Antes de vincular o persistir nada: una cuenta con estado distinto de 1 (eliminada, suspendida, inactiva,
     * pendiente o sin estado) se rechaza con el mensaje genérico, sin distinguir el estado.
     */
    private Usuario exigirActiva(Usuario u) {
        authSupport.exigirCuentaActiva(u);
        return u;
    }

    /**
     * P1-01 igual que antes: una cuenta ya vinculada a otro clerkId nunca se re-vincula (409). Si no, se vincula el
     * clerkId. Ya no se rechaza a la cuenta elevada (ADMIN, staff, dueño sin correo verificado o con 2FA): se vincula
     * y {@link #sync} le da una sesión de comprador, nunca su rol. Dueño con correo verificado y sin 2FA (decisión del
     * dueño, 2026-12-13): entra con su rol completo, porque el token de Clerk ya trae el correo verificado.
     */
    private Usuario vincularCuentaExistente(Usuario u, String clerkUserId, String email, String fotoUrl) {
        if (u.getClerkUserId() != null && !u.getClerkUserId().equals(clerkUserId)) {
            log.warn("[clerk-sync] P1-01 rechazado: cuenta id={} ya vinculada a otro clerkId; intento con clerkId={}",
                u.getId(), clerkUserId);
            throw new ClerkVinculoConflictoException(
                "Esta cuenta ya está vinculada a otro inicio de sesión social. Ingresá con tu método habitual.");
        }
        String elevada = cuentaElevada(u);
        if (elevada != null) {
            log.info("[clerk-sync] Cuenta elevada ({}) vinculada a login social solo como comprador: {} ({})",
                elevada, CorreoEnmascarado.enmascarar(email), clerkUserId);
        } else if (u.getRoles().stream().map(Rol::getNombreRol).anyMatch(Constants.ROL_EMPRENDEDOR::equals)) {
            log.info("[clerk-sync] Cuenta de negocio vinculada a login social: {} ({})", CorreoEnmascarado.enmascarar(email), clerkUserId);
        }
        u.setClerkUserId(clerkUserId);
        if (u.getFotoPerfilUrl() == null && !fotoUrl.isBlank()) {
            u.setFotoPerfilUrl(fotoUrl);
        }
        return usuarioRepository.save(u);
    }

    private Usuario createOAuthUser(String clerkUserId, String email,
                                     String nombre, String apellido, String fotoUrl) {
        Usuario u = new Usuario();
        u.setClerkUserId(clerkUserId);
        u.setCorreo(email);
        u.setNombre(nombre.isBlank() ? email.split("@")[0] : nombre);
        u.setApellidoPaterno(apellido.isBlank() ? "-" : apellido);
        u.setTelefono("");
        u.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        u.setEstado(1);
        if (!fotoUrl.isBlank()) {
            u.setFotoPerfilUrl(fotoUrl);
        }
        u.setContrasenaHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        String raw = clerkUserId.startsWith("user_") ? clerkUserId.substring(5) : clerkUserId;
        String identificacion = ("CL" + raw).substring(0, Math.min(20, ("CL" + raw).length()));
        u.setIdentificacion(identificacion);
        rolRepository.findByNombreRol("USUARIO_FINAL")
            .ifPresent(rol -> u.getRoles().add(rol));
        Usuario saved = usuarioRepository.save(u);
        log.info("[clerk-sync] Nuevo usuario OAuth creado: {} clerkId={}", CorreoEnmascarado.enmascarar(email), clerkUserId);
        return saved;
    }
}
