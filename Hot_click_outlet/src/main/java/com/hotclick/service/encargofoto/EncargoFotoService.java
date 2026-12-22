package com.hotclick.service.encargofoto;

import com.hotclick.dto.EncargoFotoAdminDTO;
import com.hotclick.model.SolicitudServicio;
import com.hotclick.model.Usuario;
import com.hotclick.repository.SolicitudServicioRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.utils.Constants;
import com.hotclick.utils.FormatoColones;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.hotclick.service.encargofoto.EncargoFotoEntrada.exigir;

/**
 * Encargos que nacen en /buscar/foto: el comprador los deja y el administrador de plataforma los gestiona.
 * Con {@code hotclick.foto.encargos.enabled=false} todo responde 404. No escribe datos personales en el log.
 */
@Service
public class EncargoFotoService {

    static final int TOPE_DIARIO_CUENTA = 10;
    static final int TOPE_DIARIO_IP = 20;
    static final int MAX_PAGINA = 50;
    private static final int UN_DIA = 86_400;

    static final String NUEVO = "PENDIENTE";
    static final String EN_GESTION = "EN_BUSQUEDA";
    /** Mismos estados que ya entiende «Mis solicitudes» del comprador. */
    private static final Set<String> RESUELTOS = SolicitudServicio.RESUELTOS;
    private static final Map<String, Set<String>> FILTROS = Map.of(
        "nuevo", Set.of(NUEVO),
        "gestion", Set.of(EN_GESTION),
        "resuelto", RESUELTOS,
        "todos", Set.of(NUEVO, EN_GESTION, "ENCONTRADO", "NO_ENCONTRADO", "CANCELADO"));

    private final EncargoFotoConfig config;
    private final EncargoFotoAlmacen almacen;
    private final EncargoFotoNegocios negocios;
    private final EncargoFotoCorreo correo;
    private final SolicitudServicioRepository solicitudes;
    private final UsuarioRepository usuarios;
    private final SolicitudServicioFotos fotos;
    private final TextModerationService moderacion;
    private final RateLimiter limiter;
    private final EncargoFotoAvisoAdmin avisoAdmin;

    public EncargoFotoService(EncargoFotoConfig config, EncargoFotoAlmacen almacen, EncargoFotoNegocios negocios,
                              EncargoFotoCorreo correo, SolicitudServicioRepository solicitudes,
                              UsuarioRepository usuarios, SolicitudServicioFotos fotos,
                              TextModerationService moderacion, RateLimiter limiter,
                              EncargoFotoAvisoAdmin avisoAdmin) {
        this.config = config;
        this.almacen = almacen;
        this.negocios = negocios;
        this.correo = correo;
        this.solicitudes = solicitudes;
        this.usuarios = usuarios;
        this.fotos = fotos;
        this.moderacion = moderacion;
        this.limiter = limiter;
        this.avisoAdmin = avisoAdmin;
    }

    /** 404 con el interruptor apagado, para que la función no se note desde afuera. */
    public void exigirHabilitado() {
        if (!config.habilitado()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /**
     * @param correoCuenta correo de la sesión, o null si es un invitado
     * @param llaveIp      IP reducida para el tope diario del invitado
     */
    public Long crear(EncargoFotoEntrada.Peticion peticion, String correoCuenta, String llaveIp) {
        exigirHabilitado();
        Usuario usuario = correoCuenta == null ? null : usuarios.findByCorreo(correoCuenta).orElse(null);
        EncargoFotoEntrada.Datos datos = EncargoFotoEntrada.validar(peticion, usuario != null);
        exigir(moderacion.moderar(datos.descripcion(), datos.nombre()).safe(), "Revisá el texto del encargo");
        exigirCupo(usuario, llaveIp);

        List<Long> elegidos = negocios.resolver(datos.negocios());
        SolicitudServicio s = new SolicitudServicio();
        s.setOrigen(SolicitudServicio.ORIGEN_FOTO);
        s.setUsuario(usuario);
        s.setDescripcion(datos.descripcion());
        s.setCantidad(datos.cantidad());
        s.setPresupuesto(datos.presupuesto() == null ? null : FormatoColones.colones(datos.presupuesto()));
        s.setNombreContacto(datos.nombre());
        s.setCorreoContacto(datos.correo());
        s.setTelefonoContacto(datos.telefono());
        // La referencia ya pasó por un patrón estricto (UUID): no hay nada que escapar.
        s.setFotosUrls(datos.foto() == null ? null : "[\"" + datos.foto() + "\"]");
        s.setConsentimientoEn(LocalDateTime.now(Constants.ZONA_CR));
        s.setAutorizaAvisar(!elegidos.isEmpty());
        Long id = almacen.crear(s, elegidos).getId();
        avisoAdmin.nuevo(id);
        return id;
    }

    private void exigirCupo(Usuario usuario, String llaveIp) {
        boolean hayCupo = usuario != null
            ? limiter.tryAcquireEstricto("encargo-foto:cuenta:" + usuario.getId(), TOPE_DIARIO_CUENTA, UN_DIA)
            : limiter.tryAcquireEstricto("encargo-foto:ip:" + llaveIp, TOPE_DIARIO_IP, UN_DIA);
        if (!hayCupo) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Llegaste al máximo de encargos por hoy. Probá mañana.");
        }
    }

    public Page<EncargoFotoAdminDTO> listar(String filtro, int pagina, int tamano) {
        exigirHabilitado();
        Set<String> estados = FILTROS.get(filtro == null || filtro.isBlank() ? "todos" : filtro);
        exigir(estados != null, "Filtro no válido");
        Page<SolicitudServicio> encontrados = solicitudes.findByOrigenAndEstadoIn(SolicitudServicio.ORIGEN_FOTO, estados,
            PageRequest.of(Math.max(0, pagina), Math.clamp(tamano, 1, MAX_PAGINA),
                Sort.by(Sort.Direction.DESC, "fechaCreacion", "id")));
        Map<Long, List<EncargoFotoAdminDTO.Negocio>> avisos = negocios.porEncargo(
            encontrados.getContent().stream().map(SolicitudServicio::getId).toList());
        return encontrados.map(s -> aDto(s, avisos.getOrDefault(s.getId(), List.of())));
    }

    /** Cambia el estado y la nota interna (que nunca ve el comprador). Un campo null no se toca. */
    public EncargoFotoAdminDTO actualizar(Long id, String estado, String notaInterna) {
        exigirHabilitado();
        SolicitudServicio s = almacen.buscar(id);
        if (estado != null) {
            exigir(FILTROS.get("todos").contains(estado), "Estado no válido");
            s.setEstado(estado);
        }
        if (notaInterna != null) {
            String nota = EncargoFotoEntrada.limpiar(notaInterna);
            exigir(nota.length() <= EncargoFotoEntrada.NOTA_MAX, "La nota es demasiado larga");
            s.setNotaInterna(nota.isEmpty() ? null : nota);
        }
        return conNegocios(almacen.guardar(s));
    }

    /** Respuesta al comprador: queda en «Mis solicitudes» y sale por correo si dejó uno. */
    public Map<String, Object> responder(Long id, String mensaje) {
        exigirHabilitado();
        String texto = EncargoFotoEntrada.limpiar(mensaje);
        exigir(!texto.isEmpty(), "Escribí la respuesta");
        exigir(texto.length() <= EncargoFotoEntrada.MENSAJE_MAX, "La respuesta es demasiado larga");
        SolicitudServicio s = almacen.buscar(id);
        s.setNotasAdmin(texto);
        s.setRespondidoEn(LocalDateTime.now(Constants.ZONA_CR));
        if (NUEVO.equals(s.getEstado())) s.setEstado(EN_GESTION);
        EncargoFotoAdminDTO dto = conNegocios(almacen.guardar(s));
        return Map.of("encargo", dto, "correoEnviado", correo.responder(dto.correo(), s, texto));
    }

    public EncargoFotoNegocios.Envio avisarNegocios(Long id) {
        exigirHabilitado();
        if (!config.avisarNegocios()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Avisar a negocios está apagado");
        }
        SolicitudServicio s = almacen.buscar(id);
        exigir(Boolean.TRUE.equals(s.getAutorizaAvisar()), "El comprador no autorizó avisar a negocios");
        exigir(!RESUELTOS.contains(s.getEstado()), "El encargo ya está resuelto");
        return negocios.avisar(s);
    }

    private EncargoFotoAdminDTO conNegocios(SolicitudServicio s) {
        return aDto(s, negocios.porEncargo(List.of(s.getId())).getOrDefault(s.getId(), List.of()));
    }

    private EncargoFotoAdminDTO aDto(SolicitudServicio s, List<EncargoFotoAdminDTO.Negocio> avisos) {
        Usuario u = s.getUsuario();
        return new EncargoFotoAdminDTO(s.getId(), s.getEstado(), s.getDescripcion(), s.getCantidad(), s.getPresupuesto(),
            fotos.firmarFotos(s.getFotosUrls(), true),
            s.getNombreContacto() != null || u == null ? s.getNombreContacto() : u.getNombre(),
            u != null ? u.getCorreo() : s.getCorreoContacto(),
            s.getTelefonoContacto() != null || u == null ? s.getTelefonoContacto() : u.getTelefono(),
            u != null, s.getNotaInterna(), s.getNotasAdmin(), s.getRespondidoEn(), s.getFechaCreacion(), avisos);
    }
}
