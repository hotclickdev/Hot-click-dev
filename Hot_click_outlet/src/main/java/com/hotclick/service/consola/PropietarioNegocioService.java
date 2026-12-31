package com.hotclick.service.consola;

import com.hotclick.dto.AsignarPropietarioRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.InvitacionEquipo;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CapacidadesEquipo;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.EquipoService;
import com.hotclick.service.InvitacionEquipoService;
import com.hotclick.utils.Constants;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * El ADMIN de plataforma indica quién es el dueño de un negocio. Un miembro del equipo queda como dueño en el acto; un
 * correo de afuera recibe una invitación y el dueño actual sigue siéndolo hasta que la acepte, así el negocio nunca
 * queda sin dueño. La auditoría se guarda antes del cambio y en la misma transacción: si falla, no cambia nada.
 */
@Service
public class PropietarioNegocioService {

    public static final String ACCION = "EMPRESA_PROPIETARIO";
    public static final String ACCION_INVITACION = "EMPRESA_PROPIETARIO_INVITADO";
    public static final String ASIGNADO = "ASIGNADO";
    public static final String INVITADO = "INVITADO";

    private static final String RESULTADO = "resultado";
    private static final String ENTIDAD = "MIEMBRO_EMPRESA";
    private static final int MAX_CORREO = 150;
    private static final int MAX_NOMBRE = 150;
    private static final int MAX_NEGOCIOS = 20;
    private static final Pattern FORMATO_CORREO = Pattern.compile("[^\\s@]++@[^\\s@.]++(?:\\.[^\\s@.]++)++");

    private final CompanyScope companyScope;
    private final EmpresaRepository empresas;
    private final UsuarioRepository usuarios;
    private final MiembroEmpresaRepository miembros;
    private final InvitacionEquipoRepository invitaciones;
    private final RolRepository roles;
    private final EquipoService equipoService;
    private final TraspasoPropietario traspaso;
    private final AuditoriaAdminRegistroService auditoria;

    @SuppressWarnings("java:S107") // dependencias inyectadas por Spring
    public PropietarioNegocioService(CompanyScope companyScope, EmpresaRepository empresas, UsuarioRepository usuarios,
                                     MiembroEmpresaRepository miembros, InvitacionEquipoRepository invitaciones,
                                     RolRepository roles, EquipoService equipoService, TraspasoPropietario traspaso,
                                     AuditoriaAdminRegistroService auditoria) {
        this.companyScope = companyScope;
        this.empresas = empresas;
        this.usuarios = usuarios;
        this.miembros = miembros;
        this.invitaciones = invitaciones;
        this.roles = roles;
        this.equipoService = equipoService;
        this.traspaso = traspaso;
        this.auditoria = auditoria;
    }

    @Transactional
    public Map<String, Object> asignar(Long empresaId, AsignarPropietarioRequest pedido) {
        if (!companyScope.isAdminIT()) {
            throw new AccessDeniedException("Solo el administrador de la plataforma puede cambiar el dueño");
        }
        String motivo = MotivoConsola.exigir(pedido.motivo());
        Empresa empresa = empresas.findByIdForUpdate(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada"));
        if (pedido.usuarioId() != null) {
            Usuario u = usuarios.findById(pedido.usuarioId())
                .filter(x -> esDelEquipo(x, empresaId))
                .orElseThrow(() -> new RecursoNoEncontradoException("Esa persona no es del equipo de este negocio"));
            return asignarMiembro(empresa, u, motivo);
        }
        String correo = correoValido(pedido.correo());
        Optional<Usuario> cuenta = usuarios.findByCorreo(correo);
        if (cuenta.isPresent() && esDelEquipo(cuenta.get(), empresaId)) {
            return asignarMiembro(empresa, cuenta.get(), motivo);
        }
        return invitar(empresa, correo, cuenta.orElse(null), pedido.nombre(), motivo);
    }

    private Map<String, Object> asignarMiembro(Empresa empresa, Usuario u, String motivo) {
        exigirCuentaApta(u);
        if (esUnicoDueno(u, empresa.getId())) {
            throw new IllegalArgumentException("Esa persona ya es la dueña del negocio");
        }
        auditoria.registrar(ACCION, ENTIDAD, u.getId(), empresa.getId(),
            "Dueño nuevo: usuario " + u.getId() + ". Motivo: " + motivo);
        // Una invitación de dueño vieja no puede quitarle el negocio después a quien se asigna ahora.
        revocarInvitacionesDeDueno(empresa.getId());
        // u es una entidad administrada por esta transacción: el rol nuevo se guarda al confirmar.
        if (!TraspasoPropietario.tieneRol(u, Constants.ROL_EMPRENDEDOR)) {
            u.getRoles().add(roles.findByNombreRol(Constants.ROL_EMPRENDEDOR)
                .orElseThrow(() -> new RecursoNoEncontradoException("Rol EMPRENDEDOR no configurado")));
        }
        traspaso.dejarComoUnicoDueno(u, empresa);
        return Map.of(RESULTADO, ASIGNADO);
    }

    private Map<String, Object> invitar(Empresa empresa, String correo, Usuario cuenta, String nombre, String motivo) {
        if (cuenta != null) {
            exigirCuentaApta(cuenta);
            if (miembros.countEmpresasByUsuarioId(cuenta.getId()) >= MAX_NEGOCIOS) {
                throw new IllegalArgumentException("Esa persona ya está en el máximo de negocios");
            }
        } else if (usuarios.findEliminadoByCorreo(correo)
                .filter(u -> !InvitacionEquipoService.eliminadaPorSalidaDeEquipo(u)).isPresent()) {
            throw new IllegalArgumentException("La cuenta de ese correo fue eliminada: no puede ser dueña");
        }
        String nombreFinal = nombreInvitado(nombre, cuenta);
        auditoria.registrar(ACCION_INVITACION, ENTIDAD, cuenta == null ? null : cuenta.getId(), empresa.getId(),
            "Invitación de dueño a " + correo + ". Motivo: " + motivo);
        revocarInvitacionesDeDueno(empresa.getId());
        equipoService.invitar(empresa.getId(), nombreFinal, correo, "00000000", CapacidadesEquipo.PROPIETARIO,
            companyScope.getCurrentUserId());
        return Map.of(RESULTADO, INVITADO);
    }

    private void revocarInvitacionesDeDueno(Long empresaId) {
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        for (InvitacionEquipo i : invitaciones.listarPendientes(empresaId, ahora)) {
            if (CapacidadesEquipo.PROPIETARIO.equals(i.getRolEnEmpresa())) {
                invitaciones.revocarPorId(i.getId(), empresaId, ahora);
            }
        }
    }

    private boolean esDelEquipo(Usuario u, Long empresaId) {
        return miembros.findByUsuarioIdAndEmpresaId(u.getId(), empresaId)
            .map(m -> Integer.valueOf(1).equals(m.getEstado()))
            .orElseGet(() -> empresaId.equals(u.getEmpresaId()));
    }

    private boolean esUnicoDueno(Usuario u, Long empresaId) {
        List<Long> duenos = miembros.findByEmpresaIdAndEstado(empresaId, 1).stream()
            .filter(m -> CapacidadesEquipo.PROPIETARIO.equals(m.getRolEnEmpresa()))
            .map(m -> m.getUsuario().getId())
            .toList();
        return duenos.equals(List.of(u.getId())) && traspaso.duenosSinFila(empresaId).isEmpty();
    }

    private static void exigirCuentaApta(Usuario u) {
        if (TraspasoPropietario.esCuentaPlataforma(u)) {
            throw new IllegalArgumentException("Una cuenta de la plataforma no puede ser dueña de un negocio");
        }
        if (!Integer.valueOf(Constants.ESTADO_ACTIVO).equals(u.getEstado())) {
            throw new IllegalArgumentException("La cuenta de esa persona no está activa");
        }
    }

    private static String correoValido(String correo) {
        String limpio = correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
        if (limpio.length() > MAX_CORREO || !FORMATO_CORREO.matcher(limpio).matches()) {
            throw new IllegalArgumentException("Elegí a una persona del equipo o escribí un correo válido");
        }
        return limpio;
    }

    private static String nombreInvitado(String nombre, Usuario cuenta) {
        String limpio = nombre == null ? "" : nombre.trim();
        if (limpio.isEmpty() && cuenta != null) limpio = cuenta.getNombre();
        if (limpio == null || limpio.isBlank() || limpio.length() > MAX_NOMBRE) {
            throw new IllegalArgumentException("Escribí el nombre de la persona (hasta 150 caracteres)");
        }
        return limpio;
    }
}
