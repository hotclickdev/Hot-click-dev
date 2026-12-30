package com.hotclick.service;

import com.hotclick.exception.LimiteInvitacionesEquipoException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.InvitacionEquipo;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import com.hotclick.utils.EmpresaNombre;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class EquipoService {

    static final int MAX_EMPRESAS_POR_USUARIO = 20;

    static final String MSG_TOPE_NEGOCIO =
        "Llegaste al máximo de invitaciones por día. Podés enviar más mañana.";
    static final String MSG_TOPE_DESTINATARIO =
        "Ya enviaste varias invitaciones a este correo hoy. Pedile que revise su bandeja o probá mañana.";

    /** Correos de invitación por negocio en 24 horas (invitar y reenviar suman; las canceladas también cuentan). */
    @Value("${hotclick.equipo.invitaciones.max-dia-negocio:20}")
    private int maxInvitacionesDiaNegocio = 20;
    /** De esos, cuántos puede recibir un mismo correo. */
    @Value("${hotclick.equipo.invitaciones.max-dia-destinatario:3}")
    private int maxInvitacionesDiaDestinatario = 3;

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;
    @Autowired private NotificacionEmailService notificacionEmailService;
    @Autowired private TenantService tenantService;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private InvitacionEquipoRepository invitacionRepository;
    @Autowired private SesionesUsuarioService sesionesUsuarioService;
    @Autowired private InvitacionEquipoService invitacionEquipoService;
    @Autowired private com.hotclick.service.telegram.TelegramRevocacionMiembro telegramRevocacionMiembro;

    /** Equipo completo, con datos de contacto. El llamador debe haber verificado que puede gestionar {@code empresaId}. */
    public List<Map<String, Object>> listar(Long empresaId) {
        return miembroEmpresaRepository.findByEmpresaIdAndEstado(empresaId, 1).stream()
            .map(this::filaMiembro)
            .toList();
    }

    /** Lo que un Empleado ve de sus compañeros: nombre y rol. Nada de correo, teléfono, foto, estado ni id. */
    public List<Map<String, Object>> listarParaCompaneros(Long empresaId) {
        return miembroEmpresaRepository.findByEmpresaIdAndEstado(empresaId, 1).stream()
            .map(EquipoService::filaCompanero)
            .toList();
    }

    private static Map<String, Object> filaCompanero(MiembroEmpresa m) {
        Map<String, Object> r = new HashMap<>();
        r.put("nombre", m.getUsuario().getNombre());
        r.put("apellidoPaterno", m.getUsuario().getApellidoPaterno());
        r.put("rolEnEmpresa", m.getRolEnEmpresa());
        return r;
    }

    /**
     * R-019: invitaciones pendientes del negocio para que el dueño las vea en «Mi Equipo». Nunca devuelve el token
     * ni su hash: solo nombre, correo, rol y vencimiento. El llamador debe haber verificado que puede gestionar
     * {@code empresaId}.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarInvitacionesPendientes(Long empresaId) {
        return invitacionRepository.listarPendientes(empresaId, LocalDateTime.now(Constants.ZONA_CR)).stream()
            .map(i -> {
                Map<String, Object> r = new HashMap<>();
                r.put("id", i.getId());
                r.put("nombre", i.getNombre());
                r.put("correo", i.getCorreo());
                r.put("rolEnEmpresa", i.getRolEnEmpresa());
                r.put("venceEn", i.getVenceEn());
                r.put("fechaCreacion", i.getFechaCreacion());
                return r;
            })
            .toList();
    }

    /**
     * Invita al equipo de {@code empresaId}. NUNCA agrega al miembro ni crea el Usuario: solo emite una invitación
     * pendiente de un solo uso que la persona acepta con el enlace del correo. El resultado es indistinguible para
     * quien invita (exista o no la cuenta, ya sea miembro, esté suspendida/inactiva o en el tope de negocios): en esos casos no
     * se emite invitación usable y no se manda correo, pero tampoco se lanza ningún error. La empresa se resuelve UNA
     * vez con lock pesimista (cupo del plan sin TOCTOU). El llamador debe haber verificado que puede gestionar
     * {@code empresaId}.
     */
    @Transactional
    public void invitar(Long empresaId, String nombre, String correoNorm,
                        String telefono, String rolEnEmpresa) {
        invitar(empresaId, nombre, correoNorm, telefono, rolEnEmpresa, null);
    }

    /** @return {@code true} si se emitió una invitación usable (y saldrá el correo); {@code false} si no (sin error). */
    @Transactional
    public boolean invitar(Long empresaId, String nombre, String correoNorm,
                        String telefono, String rolEnEmpresa, Long invitaUsuarioId) {
        if (empresaId == null) throw new com.hotclick.exception.EmpresaRequeridaException();
        Empresa empresa = empresaRepository.findByIdForUpdate(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada"));
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        long pendientes = invitacionRepository.contarPendientesExcluyendoCorreo(empresa.getId(), correoNorm, ahora);
        tenantService.verificarLimiteUsuariosEquipo(empresa.getId(), pendientes);
        exigirTopeDiario(empresa.getId(), correoNorm, ahora);
        // La invitación viva anterior de este correo y negocio deja de servir, se emita o no una nueva.
        invitacionRepository.revocarPendientes(empresa.getId(), correoNorm, ahora);
        // findByCorreo ignora ELIMINADAS; el camino de reactivación (SALIDA_EQUIPO) las busca aparte.
        Optional<Usuario> existente = usuarioRepository.findByCorreo(correoNorm)
            .or(() -> usuarioRepository.findEliminadoByCorreo(correoNorm));
        if (existente.isPresent() && !puedeInvitarseCuentaExistente(existente.get(), empresa)) {
            return false;
        }
        // SCALE1: no hay N+1. Es UNA invitación (un INSERT y un correo, sin bucle); la empresa ya viene cargada por
        // findByIdForUpdate y EmpresaNombre.mostrar solo lee sus columnas; de `existente` solo se leen id/estado/motivo
        // (sin tocar roles ni otras colecciones lazy). El INSERT vive en InvitacionEquipoService.emitir.
        String token = invitacionEquipoService.emitir(empresa, nombre, correoNorm, telefono, rolEnEmpresa, invitaUsuarioId, ahora);
        // Cuenta nueva (true) = la persona tiene que definir una contraseña: no existe cuenta, o está ELIMINADA
        // y no puede iniciar sesión. false solo si es una cuenta ACTIVA que entra con su contraseña habitual.
        boolean cuentaNueva = existente.isEmpty() || !esActiva(existente.get());
        String negocio = EmpresaNombre.mostrar(empresa, null);
        trasConfirmar(() -> notificacionEmailService.enviarInvitacionMiembro(
            correoNorm, nombre.trim(), rolEnEmpresa, negocio, cuentaNueva, token));
        return true;
    }

    /** El correo sale solo si la invitación quedó guardada; si la transacción falla, no llega un enlace que no sirve. */
    private static void trasConfirmar(Runnable envio) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            envio.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                envio.run();
            }
        });
    }

    /**
     * Reenvía una invitación pendiente de {@code empresaId} con los datos guardados. Del token solo existe el hash, así
     * que se emite otro y el anterior queda revocado (lo hace {@link #invitar}, con sus mismas reglas y cupo). Id
     * ajeno, usado, revocado o vencido: el mismo 404. El negocio se bloquea antes de leer la invitación para que una
     * revocación simultánea no reviva.
     */
    @Transactional
    public void reenviarInvitacion(Long invitacionId, Long empresaId, Long invitaUsuarioId) {
        bloquearNegocio(empresaId);
        InvitacionEquipo i = invitacionRepository
            .findPendiente(invitacionId, empresaId, LocalDateTime.now(Constants.ZONA_CR))
            .orElseThrow(EquipoService::invitacionNoEncontrada);
        invitar(empresaId, i.getNombre(), i.getCorreo(), i.getTelefono(), i.getRolEnEmpresa(), invitaUsuarioId);
    }

    /** Revoca una invitación pendiente de {@code empresaId}. Id ajeno, usado, revocado o vencido: el mismo 404. */
    @Transactional
    public void revocarInvitacion(Long invitacionId, Long empresaId) {
        bloquearNegocio(empresaId);
        if (invitacionRepository.revocarPorId(invitacionId, empresaId, LocalDateTime.now(Constants.ZONA_CR)) != 1) {
            throw invitacionNoEncontrada();
        }
    }

    /**
     * Topes de envío en las últimas 24 horas. Se cuenta con el negocio ya bloqueado (dos envíos a la vez no pasan
     * juntos) y sobre todas las filas emitidas, así cancelar o reenviar no abre lugar para más correos.
     */
    private void exigirTopeDiario(Long empresaId, String correoNorm, LocalDateTime ahora) {
        LocalDateTime desde = ahora.minusDays(1);
        if (invitacionRepository.contarEmitidasDesde(empresaId, desde) >= maxInvitacionesDiaNegocio) {
            throw new LimiteInvitacionesEquipoException(MSG_TOPE_NEGOCIO);
        }
        if (invitacionRepository.contarEmitidasACorreoDesde(empresaId, correoNorm, desde) >= maxInvitacionesDiaDestinatario) {
            throw new LimiteInvitacionesEquipoException(MSG_TOPE_DESTINATARIO);
        }
    }

    private void bloquearNegocio(Long empresaId) {
        if (empresaId == null) throw new com.hotclick.exception.EmpresaRequeridaException();
        empresaRepository.findByIdForUpdate(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada"));
    }

    private static RecursoNoEncontradoException invitacionNoEncontrada() {
        return new RecursoNoEncontradoException("Esta invitación ya no está pendiente");
    }

    private static boolean esActiva(Usuario u) {
        return Integer.valueOf(Constants.ESTADO_ACTIVO).equals(u.getEstado());
    }

    /**
     * Cuenta existente: ACTIVA, o ELIMINADA con motivo SALIDA_EQUIPO (la reactiva su propio token al aceptar, no
     * invitar()). ELIMINADA por admin / borrado de datos / motivo NULL (filas anteriores), SUSPENDIDA, INACTIVA y
     * PENDIENTE no reciben invitación usable ni se reactivan; el dueño ve la misma respuesta (fail-closed). Además no
     * debe ser miembro activo de este equipo y debe tener cupo de negocios.
     */
    private boolean puedeInvitarseCuentaExistente(Usuario u, Empresa empresa) {
        return (esActiva(u) || InvitacionEquipoService.eliminadaPorSalidaDeEquipo(u))
            && !miembroEmpresaRepository.existsByUsuarioIdAndEmpresaIdAndEstado(u.getId(), empresa.getId(), 1)
            && miembroEmpresaRepository.countEmpresasByUsuarioId(u.getId()) < MAX_EMPRESAS_POR_USUARIO;
    }

    /** Bloquea el negocio: un cambio de rol y un «Quitar» simultáneos no se pisan (no revive a quien se quitó). */
    @Transactional
    public Map<String, Object> cambiarRol(Long usuarioId, Long empresaId, String nuevoRol) {
        bloquearNegocio(empresaId);
        MiembroEmpresa m = miembroEmpresaRepository
            .findByUsuarioIdAndEmpresaIdAndEstado(usuarioId, empresaId, 1)
            .orElseThrow(() -> new RecursoNoEncontradoException("Miembro no encontrado en tu equipo"));
        if ("PROPIETARIO".equals(m.getRolEnEmpresa())) {
            throw new IllegalArgumentException("No puedes cambiar el rol del propietario");
        }
        m.setRolEnEmpresa(nuevoRol);
        miembroEmpresaRepository.save(m);
        return Map.of("rolEnEmpresa", nuevoRol);
    }

    /** true si el miembro activo de esa empresa es ADMIN o PROPIETARIO (si no existe, cambiarRol responde 404). */
    public boolean esAdminOPropietario(Long usuarioId, Long empresaId) {
        return miembroEmpresaRepository.findByUsuarioIdAndEmpresaIdAndEstado(usuarioId, empresaId, 1)
            .map(m -> "ADMIN".equals(m.getRolEnEmpresa()) || "PROPIETARIO".equals(m.getRolEnEmpresa()))
            .orElse(false);
    }

    /**
     * Quita a la persona de {@code empresaId} y le corta el acceso en el acto, tenga o no otros negocios: la membresía
     * queda inactiva, {@code usuario.empresa} deja de apuntar a este negocio y se cierran todas sus sesiones (si tiene
     * otro negocio, vuelve a entrar y queda en ese).
     */
    @Transactional
    public void eliminar(Long usuarioId, Long empresaId, Long currentUserId) {
        if (usuarioId.equals(currentUserId)) {
            throw new IllegalArgumentException("No puedes eliminarte a ti mismo");
        }
        bloquearNegocio(empresaId);
        MiembroEmpresa m = miembroEmpresaRepository
            .findByUsuarioIdAndEmpresaIdAndEstado(usuarioId, empresaId, 1)
            .orElseThrow(() -> new RecursoNoEncontradoException("Miembro no encontrado en tu equipo"));
        if ("PROPIETARIO".equals(m.getRolEnEmpresa())) {
            throw new IllegalArgumentException("No puedes eliminar al propietario del negocio");
        }
        // O6: el bot de Telegram se corta ANTES de desactivar la membresía (revocar() exige membresía activa).
        // Solo bloquea/limpia esta empresa; las otras empresas del usuario no se tocan.
        telegramRevocacionMiembro.revocar(usuarioId, empresaId);
        m.setEstado(0);
        miembroEmpresaRepository.save(m);
        List<MiembroEmpresa> otras = miembroEmpresaRepository.findByUsuarioIdAndEstado(usuarioId, 1);
        usuarioRepository.findById(usuarioId).ifPresent(u -> cortarAcceso(u, empresaId, otras));
    }

    private void cortarAcceso(Usuario u, Long empresaId, List<MiembroEmpresa> otras) {
        if (empresaId.equals(u.getEmpresaId())) {
            u.setEmpresa(otras.stream().min(Comparator.comparing(MiembroEmpresa::getId))
                .map(MiembroEmpresa::getEmpresa).orElse(null));
        }
        // Solo una cuenta ACTIVA, sin motivo y sin otro negocio se marca SALIDA_EQUIPO. Eliminada por admin, bloqueada,
        // suspendida, inactiva o con cualquier motivo previo: conserva su estado; si no, la salida "lavaría" la
        // decisión del admin y la invitación reactivaría la cuenta.
        if (otras.isEmpty() && esActiva(u) && u.getMotivoEliminacion() == null) {
            u.setEstado(Constants.ESTADO_ELIMINADO);
            u.setMotivoEliminacion(Constants.MOTIVO_ELIMINACION_SALIDA_EQUIPO);
        }
        sesionesUsuarioService.cortarSesiones(u); // también guarda al usuario
    }

    /**
     * QA3-P02: parte el nombre completo del formulario (un solo campo) en {nombre, apellidoPaterno, apellidoMaterno}.
     * El apellido va al final: "Ana María Pérez" -> nombre "Ana María", apellido "Pérez". Con 4 o más palabras
     * las dos últimas son los apellidos (formato de Costa Rica): "Juan Carlos Pérez Mora". Antes la primera palabra
     * era el nombre y todo el resto el apellido ("PRUEBA QA3 Editor" -> nombre "PRUEBA", apellido "QA3 Editor").
     * Una sola palabra se guarda como nombre y el apellido queda en "Miembro" (columna NOT NULL).
     */
    static String[] partirNombreCompleto(String nombreCompleto) {
        String[] p = nombreCompleto.trim().split("\\s+");
        if (p.length == 1) return new String[] {p[0], "Miembro", null};
        if (p.length == 2) return new String[] {p[0], p[1], null};
        if (p.length == 3) return new String[] {p[0] + " " + p[1], p[2], null};
        String nombre = String.join(" ", java.util.Arrays.copyOfRange(p, 0, p.length - 2));
        return new String[] {nombre, p[p.length - 2], p[p.length - 1]};
    }

    private Map<String, Object> filaMiembro(MiembroEmpresa m) {
        Usuario u = m.getUsuario();
        Map<String, Object> r = new HashMap<>();
        r.put("id", u.getId());
        r.put("nombre", u.getNombre());
        r.put("apellidoPaterno", u.getApellidoPaterno());
        r.put("correo", u.getCorreo());
        r.put("telefono", u.getTelefono());
        r.put("fotoPerfilUrl", u.getFotoPerfilUrl());
        r.put("estado", u.getEstado());
        r.put("rolEnEmpresa", m.getRolEnEmpresa());
        r.put("fechaIngreso", m.getFechaIngreso());
        return r;
    }
}
