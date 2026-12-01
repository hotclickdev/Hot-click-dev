package com.hotclick.service;

import com.hotclick.dto.TicketSoporteUpdateRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.TicketSoporte;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.TicketSoporteRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class TicketSoporteService {

    private static final Logger log = LoggerFactory.getLogger(TicketSoporteService.class);
    private static final Set<String> ESTADOS_FILTRO = Set.of(
        TicketSoporte.ABIERTO, TicketSoporte.ASIGNADO, TicketSoporte.RESUELTO);
    private static final String ACCION_ASIGNAR = "ASIGNAR";
    private static final String ACCION_RESOLVER = "RESOLVER";

    private final TicketSoporteRepository ticketRepo;
    private final EmpresaRepository empresaRepo;
    private final CompanyScope companyScope;
    private final InputSanitizer sanitizer;
    private final ResendEmailService emailService;
    private final EmailLayoutHelper layout;
    private final SupabaseStorageService storage;

    @Value("${soporte.tickets.email:hotclick.cr@gmail.com}")
    private String soporteTicketsEmail;

    public TicketSoporteService(
            TicketSoporteRepository ticketRepo,
            EmpresaRepository empresaRepo,
            CompanyScope companyScope,
            InputSanitizer sanitizer,
            ResendEmailService emailService,
            EmailLayoutHelper layout,
            SupabaseStorageService storage) {
        this.storage = storage;
        this.ticketRepo = ticketRepo;
        this.empresaRepo = empresaRepo;
        this.companyScope = companyScope;
        this.sanitizer = sanitizer;
        this.emailService = emailService;
        this.layout = layout;
    }

    /** Nombre que genera StorageUploadHelper: UUID canónico 8-4-4-4-12 en hex + extensión de imagen; nada de subcarpetas ni query. */
    private static final java.util.regex.Pattern NOMBRE_FOTO =
        java.util.regex.Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(jpg|jpeg|png|gif|webp|avif)");

    /** Prefijo de la clave privada de las fotos de ticket de un negocio. */
    public static String carpetaFotos(Long empresaId) {
        return CARPETA_FOTOS + "empresa-" + empresaId;
    }

    private static final String CARPETA_FOTOS = "Soporte/Tickets/";


    /**
     * Seguridad (BAJO 1): la foto solo puede ser una subida por {@code POST /fotos} de este mismo negocio.
     * Desde el filtro de imágenes las fotos de soporte son datos del cliente y van al bucket PRIVADO:
     * se guarda la clave {@code Soporte/Tickets/empresa-<token>/<uuid>.<ext>}, no una URL pública.
     * Cualquier otra cosa (URL, otra carpeta, traversal) → 400.
     */
    void validarFotoUrl(String url, Long empresaId) {
        String prefijo = carpetaFotos(empresaId) + "/";
        if (!url.startsWith(prefijo) || !NOMBRE_FOTO.matcher(url.substring(prefijo.length())).matches()) {
            throw new IllegalArgumentException("La foto del ticket no es válida");
        }
    }

    /** true si la foto está en el bucket privado (tickets nuevos); las viejas guardaban una URL pública. */
    static boolean fotoPrivada(String foto) {
        return foto != null && foto.startsWith(CARPETA_FOTOS) && !foto.contains("..");
    }

    /** Foto privada lista para servir. */
    public static final class FotoPrivada {
        private final byte[] bytes;
        private final String contentType;

        FotoPrivada(byte[] bytes, String contentType) {
            this.bytes = bytes;
            this.contentType = contentType;
        }

        public byte[] bytes() { return bytes; }
        public String contentType() { return contentType; }
    }

    /** Bytes de la foto privada de un ticket. Solo el staff de plataforma (inbox de soporte). */
    @Transactional(readOnly = true)
    public FotoPrivada leerFotoAdmin(Long id) {
        assertAdminInbox();
        TicketSoporte t = buscar(id);
        if (!fotoPrivada(t.getFotoUrl()) || storage == null) {
            throw new RecursoNoEncontradoException("El ticket no tiene foto privada");
        }
        return new FotoPrivada(storage.leerPrivado(t.getFotoUrl()),
            com.hotclick.service.storage.StorageUrlHelper.contentTypeImagen(t.getFotoUrl()));
    }

    @Transactional
    public Map<String, Object> crear(String titulo, String descripcion, String fotoUrl) {
        if (titulo == null || titulo.isBlank()) {
            throw new IllegalArgumentException("El título es requerido");
        }
        if (descripcion == null || descripcion.isBlank()) {
            throw new IllegalArgumentException("La descripción es requerida");
        }
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            throw new IllegalArgumentException("No se pudo determinar el negocio del usuario");
        }
        Empresa empresa = empresaRepo.findById(empresaId)
            .orElseThrow(() -> new IllegalArgumentException("Negocio no encontrado"));
        Usuario usuario = companyScope.getCurrentUser();

        TicketSoporte t = new TicketSoporte();
        t.setEmpresa(empresa);
        t.setUsuario(usuario);
        t.setTitulo(sanitizer.cleanWithLimit(titulo.trim(), 150));
        t.setDescripcion(sanitizer.cleanWithLimit(descripcion.trim(), 4000));
        t.setPrioridad(TicketSoporte.PRIORIDAD_BAJA);
        if (fotoUrl != null && !fotoUrl.isBlank()) {
            validarFotoUrl(fotoUrl.trim(), empresaId);
            t.setFotoUrl(sanitizer.cleanWithLimit(fotoUrl.trim(), 500));
        }
        TicketSoporte guardado = ticketRepo.save(t);
        notificarPorEmail(guardado, empresa, usuario);
        return toMap(guardado);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarAdmin(Long empresaId, String estado) {
        assertAdminInbox();
        if (empresaId != null) {
            companyScope.assertCanAccess(empresaId);
        }
        String estadoNorm = normalizarEstadoFiltro(estado);
        return ticketRepo.findAdminFiltrado(empresaId, estadoNorm).stream()
            .map(this::toMap)
            .toList();
    }

    @Transactional
    public Map<String, Object> actualizarAdmin(Long id, TicketSoporteUpdateRequest req) {
        assertAdminInbox();
        String accion = req.getAccion() == null ? "" : req.getAccion().trim().toUpperCase(Locale.ROOT);
        if (ACCION_ASIGNAR.equals(accion)) {
            return asignar(id);
        }
        if (ACCION_RESOLVER.equals(accion)) {
            return resolver(id, req.getNotasAdmin());
        }
        throw new IllegalArgumentException("Acción inválida: use ASIGNAR o RESOLVER");
    }

    private Map<String, Object> asignar(Long id) {
        TicketSoporte t = buscar(id);
        if (TicketSoporte.RESUELTO.equals(t.getEstado())) {
            throw new IllegalStateException("El ticket ya está resuelto");
        }
        Usuario admin = companyScope.getCurrentUser();
        if (admin == null) {
            throw new IllegalStateException("No se pudo identificar al administrador");
        }
        t.setAsignado(admin);
        t.setEstado(TicketSoporte.ASIGNADO);
        t.setFechaAsignacion(LocalDateTime.now(Constants.ZONA_CR));
        return toMap(ticketRepo.save(t));
    }

    private Map<String, Object> resolver(Long id, String notasAdmin) {
        TicketSoporte t = buscar(id);
        if (TicketSoporte.RESUELTO.equals(t.getEstado())) {
            throw new IllegalStateException("El ticket ya está resuelto");
        }
        if (t.getAsignado() == null) {
            Usuario admin = companyScope.getCurrentUser();
            if (admin != null) {
                t.setAsignado(admin);
                t.setFechaAsignacion(LocalDateTime.now(Constants.ZONA_CR));
            }
        }
        t.setEstado(TicketSoporte.RESUELTO);
        t.setFechaResolucion(LocalDateTime.now(Constants.ZONA_CR));
        if (notasAdmin != null && !notasAdmin.isBlank()) {
            t.setNotasAdmin(sanitizer.cleanWithLimit(notasAdmin.trim(), 2000));
        }
        return toMap(ticketRepo.save(t));
    }

    private TicketSoporte buscar(Long id) {
        TicketSoporte t = ticketRepo.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Ticket", id));
        companyScope.assertCanAccessNullable(
            t.getEmpresa() != null ? t.getEmpresa().getId() : null);
        return t;
    }

    private void assertAdminInbox() {
        if (!companyScope.isAdminIT() && !companyScope.hasAuthority(Constants.PERM_GLOBAL_COMPANIES)) {
            throw new TenantAccessDeniedException("Solo el staff de plataforma puede gestionar tickets");
        }
    }

    private String normalizarEstadoFiltro(String estado) {
        if (estado == null || estado.isBlank() || "ALL".equalsIgnoreCase(estado)) {
            return null;
        }
        String norm = estado.trim().toUpperCase(Locale.ROOT);
        if (!ESTADOS_FILTRO.contains(norm)) {
            throw new IllegalArgumentException("Estado inválido");
        }
        return norm;
    }

    Map<String, Object> toMap(TicketSoporte t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("titulo", t.getTitulo());
        m.put("descripcion", t.getDescripcion());
        // Foto privada: el inbox la pide autenticado por el endpoint del admin; nunca se expone la clave.
        m.put("fotoUrl", fotoPrivada(t.getFotoUrl()) ? "/api/admin/soporte/tickets/" + t.getId() + "/foto" : t.getFotoUrl());
        m.put("fotoPrivada", fotoPrivada(t.getFotoUrl()));
        m.put("estado", t.getEstado());
        m.put("prioridad", t.getPrioridad());
        m.put("notasAdmin", t.getNotasAdmin());
        m.put("fechaCreacion", t.getFechaCreacion());
        m.put("fechaAsignacion", t.getFechaAsignacion());
        m.put("fechaResolucion", t.getFechaResolucion());
        if (t.getEmpresa() != null) {
            m.put("empresaId", t.getEmpresa().getId());
            m.put("empresaNombre", t.getEmpresa().getNombreComercial() != null
                ? t.getEmpresa().getNombreComercial()
                : t.getEmpresa().getNombreEmpresa());
            m.put("empresaSlug", t.getEmpresa().getSlug());
        }
        Usuario u = t.getUsuario();
        if (u != null) {
            m.put("usuarioId", u.getId());
            m.put("usuarioNombre", u.getNombre());
            m.put("usuarioCorreo", u.getCorreo());
        }
        Usuario a = t.getAsignado();
        if (a != null) {
            m.put("asignadoId", a.getId());
            m.put("asignadoNombre", a.getNombre());
            m.put("asignadoCorreo", a.getCorreo());
        }
        return m;
    }

    private void notificarPorEmail(TicketSoporte t, Empresa empresa, Usuario usuario) {
        Thread.ofVirtual().start(() -> {
            try {
                String asunto = "[HOTCLICK SOPORTE] " + layout.esc(t.getTitulo()) + " — " + layout.esc(empresa.getNombreEmpresa());
                String html = "<div style='font-family:sans-serif;max-width:600px'>" +
                    "<h2 style='color:#1747A8'>Nuevo ticket de soporte</h2>" +
                    "<table style='border-collapse:collapse;width:100%'>" +
                    "<tr><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Negocio</td>" +
                    "<td style='padding:6px 12px'>" + layout.esc(empresa.getNombreEmpresa()) + "</td></tr>" +
                    "<tr style='background:#f9fafb'><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Usuario</td>" +
                    "<td style='padding:6px 12px'>" + (usuario != null ? layout.esc(usuario.getNombre()) + " (" + layout.esc(usuario.getCorreo()) + ")" : "—") + "</td></tr>" +
                    "<tr><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Título</td>" +
                    "<td style='padding:6px 12px'>" + layout.esc(t.getTitulo()) + "</td></tr>" +
                    "<tr style='background:#f9fafb'><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Descripción</td>" +
                    "<td style='padding:6px 12px'>" + layout.esc(t.getDescripcion()) + "</td></tr>" +
                    (t.getFotoUrl() != null
                        ? "<tr><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Foto</td>" +
                          "<td style='padding:6px 12px'><a href='" + layout.esc(t.getFotoUrl()) + "'>" + layout.esc(t.getFotoUrl()) + "</a></td></tr>"
                        : "") +
                    "</table>" +
                    "</div>";
                emailService.send(soporteTicketsEmail, asunto, html);
            } catch (Exception e) {
                log.warn("[soporte/tickets] No se pudo enviar email de notificación id={}: {}", t.getId(), e.getMessage());
            }
        });
    }
}
