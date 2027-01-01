package com.hotclick.service.pedido;

import com.hotclick.model.Bodega;
import com.hotclick.model.CobroQrParada;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.RutaEntrega;
import com.hotclick.model.RutaEntregaPedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.CobroQrParadaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.RutaEntregaPedidoRepository;
import com.hotclick.repository.RutaEntregaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PedidoService;
import com.hotclick.service.envio.ContraEntregaPolitica;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Rutas de reparto por enlace (spec contra entrega, pieza 2). El admin de plataforma arma la ruta con pedidos de
 * Envío Normal y le manda al repartidor un enlace; el repartidor (sin cuenta) marca cada parada entregada o no.
 *
 * <ul>
 *   <li>Token: 32 bytes de {@link SecureRandom} en base64url. Se devuelve una sola vez; en la base va su SHA-256.</li>
 *   <li>Token inválido, vencido o revocado: el mismo vacío (404 idéntico).</li>
 *   <li>Un token solo ve y toca las paradas de su ruta.</li>
 *   <li>Entregado lleva el pedido a ENTREGADO por {@link PedidoService#cambiarEstado}; no acredita nada.</li>
 * </ul>
 */
@Service
public class RutaEntregaService {

    static final int BYTES_TOKEN = 32;
    static final int MAX_PEDIDOS = 50;
    static final int MAX_MOTIVO = 200;
    static final int MAX_NOMBRE = 100;
    static final int MAX_EFECTIVO = 100_000_000;
    static final int DIAS_RECIENTES = 7;

    /** Estados desde los que un pedido puede salir a repartirse. */
    static final Set<String> ESTADOS_DESPACHABLES = Set.of(
        Constants.PEDIDO_PENDIENTE, Constants.PEDIDO_PENDIENTE_COMPROBANTE,
        Constants.PEDIDO_PAGADO, Constants.PEDIDO_CONFIRMADO,
        Constants.PEDIDO_PREPARANDO, Constants.PEDIDO_EN_PREPARACION,
        Constants.PEDIDO_LISTO_RETIRO, Constants.PEDIDO_ENVIADO);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RutaEntregaRepository rutaRepository;
    private final RutaEntregaPedidoRepository paradaRepository;
    private final PedidoRepository pedidoRepository;
    private final PedidoService pedidoService;
    private final PedidoDespachoVerificador despachoVerificador;
    private final ContraEntregaPolitica contraEntregaPolitica;
    private final CompanyScope companyScope;
    private final AuditoriaAdminRegistroService auditoria;
    private final String appUrl;

    public RutaEntregaService(RutaEntregaRepository rutaRepository, RutaEntregaPedidoRepository paradaRepository,
                              PedidoRepository pedidoRepository, PedidoService pedidoService,
                              PedidoDespachoVerificador despachoVerificador, ContraEntregaPolitica contraEntregaPolitica,
                              CompanyScope companyScope, AuditoriaAdminRegistroService auditoria,
                              @Value("${app.url:https://hotclick.lat}") String appUrl) {
        this.rutaRepository = rutaRepository;
        this.paradaRepository = paradaRepository;
        this.pedidoRepository = pedidoRepository;
        this.pedidoService = pedidoService;
        this.despachoVerificador = despachoVerificador;
        this.contraEntregaPolitica = contraEntregaPolitica;
        this.companyScope = companyScope;
        this.auditoria = auditoria;
        this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    }

    /** M-QR: cobros por QR de las paradas (opcional para no tocar el constructor de las pruebas existentes). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CobroQrParadaRepository cobrosQr;

    void setCobrosQrParaTest(CobroQrParadaRepository r) { this.cobrosQr = r; }

    static final String MSG_QR_ABIERTO =
        "Hay un cobro por QR abierto en esta parada: esperá el pago o cancelá el QR antes de cerrar la parada.";

    // ── Contrato ─────────────────────────────────────────────────────────────────────────────

    public record CrearRutaRequest(String nombreRepartidor, String telefonoWhatsapp, List<Long> pedidoIds) {}

    public record RutaCreada(Long id, String url, String whatsappUrl) {}

    public record ParadaAdmin(Long pedidoId, String numeroPedido, Integer orden, String resultado,
                              Integer efectivoReportado, String motivo, LocalDateTime actualizadoEn,
                              long cobrarEfectivo, boolean efectivoConfirmado) {}

    public record RutaAdmin(Long id, String nombreRepartidor, String telefonoWhatsapp, LocalDateTime creadaEn,
                            LocalDateTime expiraEn, String estado, List<ParadaAdmin> paradas) {}

    public record Comprador(String nombre, String telefono) {}

    public record Direccion(String texto) {}

    public record Negocio(String nombre, String telefono, String direccionRecogida) {}

    /**
     * M-QR: cobro por QR de la parada. estado ABIERTO (url, monto, expiraEn) o PAGADO (solo entregar).
     * Sin ids internos ni id de sesión de ONVO.
     */
    public record CobroQrPublico(String estado, String url, Integer monto, LocalDateTime expiraEn) {
        public static final String ABIERTO = "ABIERTO";
        public static final String PAGADO = "PAGADO";
    }

    public record ParadaPublica(Long pedidoId, String numeroPedido, Integer orden, String resultado,
                                Comprador comprador, Direccion direccion, Negocio negocio, long cobrarEfectivo,
                                CobroQrPublico cobroQr) {}

    public record RutaPublica(String repartidor, LocalDate fecha, List<ParadaPublica> paradas) {}

    // ── Admin ────────────────────────────────────────────────────────────────────────────────

    @Transactional
    public RutaCreada crear(CrearRutaRequest req) {
        exigirAdminPlataforma();
        if (req == null) throw new IllegalArgumentException("Faltan los datos de la ruta.");
        String nombre = req.nombreRepartidor() == null ? "" : req.nombreRepartidor().trim();
        if (nombre.isEmpty() || nombre.length() > MAX_NOMBRE) {
            throw new IllegalArgumentException("Escribí el nombre del repartidor (máximo 100 caracteres).");
        }
        String telefono = telefonoWhatsapp(req.telefonoWhatsapp());
        List<Long> ids = idsUnicos(req.pedidoIds());

        Map<Long, Pedido> pedidos = pedidoRepository.findAllById(ids).stream()
            .collect(Collectors.toMap(Pedido::getId, Function.identity()));
        for (Long id : ids) {
            Pedido p = pedidos.get(id);
            if (p == null) throw new IllegalArgumentException("No existe el pedido " + id + ".");
            validarRepartible(p);
        }
        LocalDateTime ahora = ahora();
        List<Long> ocupados = paradaRepository.pedidosEnRutaActiva(ids, ahora);
        if (!ocupados.isEmpty()) {
            throw new IllegalArgumentException("El pedido " + ocupados.get(0) + " ya está en otra ruta activa.");
        }

        String token = nuevoToken();
        RutaEntrega ruta = new RutaEntrega();
        ruta.setTokenHash(hash(token));
        ruta.setNombreRepartidor(nombre);
        ruta.setTelefonoWhatsapp(telefono);
        ruta.setCreadaPorUsuarioId(companyScope.idActorAuditoria());
        ruta.setCreadaEn(ahora);
        ruta.setExpiraEn(LocalDate.now(Constants.ZONA_CR).plusDays(2).atStartOfDay());
        int orden = 1;
        for (Long id : ids) {
            RutaEntregaPedido parada = new RutaEntregaPedido();
            parada.setRuta(ruta);
            parada.setPedido(pedidos.get(id));
            parada.setOrden(orden++);
            ruta.getParadas().add(parada);
        }
        ruta = rutaRepository.saveAndFlush(ruta);
        auditoria.registrar("RUTA_ENTREGA_CREAR", "RUTA_ENTREGA", ruta.getId(), null, "pedidos=" + ids);

        String url = appUrl + "/repartidor/" + token;
        String mensaje = "Hola " + nombre + ", esta es tu ruta de entregas de HotClick: " + url;
        String whatsappUrl = "https://wa.me/" + telefono + "?text=" + URLEncoder.encode(mensaje, StandardCharsets.UTF_8);
        return new RutaCreada(ruta.getId(), url, whatsappUrl);
    }

    @Transactional(readOnly = true)
    public List<RutaAdmin> listar() {
        exigirAdminPlataforma();
        LocalDateTime ahora = ahora();
        return rutaRepository.recientes(ahora.minusDays(DIAS_RECIENTES)).stream()
            .map(r -> new RutaAdmin(r.getId(), r.getNombreRepartidor(), r.getTelefonoWhatsapp(), r.getCreadaEn(),
                r.getExpiraEn(), estado(r, ahora), r.getParadas().stream()
                    .map(p -> new ParadaAdmin(p.getPedido().getId(), p.getPedido().getNumeroPedido(), p.getOrden(),
                        p.getResultado(), p.getEfectivoReportado(), p.getMotivo(), p.getActualizadoEn(),
                        cobrarEfectivo(p.getPedido()), efectivoConfirmado(p.getPedido())))
                    .toList()))
            .toList();
    }

    /** @return false si la ruta no existe. Revocar una ya revocada no es error. */
    @Transactional
    public boolean revocar(Long id) {
        exigirAdminPlataforma();
        Optional<RutaEntrega> ruta = rutaRepository.findById(id);
        if (ruta.isEmpty()) return false;
        if (!ruta.get().isRevocada()) {
            ruta.get().setRevocada(true); // entidad gestionada: se guarda al cerrar la transacción
            auditoria.registrar("RUTA_ENTREGA_REVOCAR", "RUTA_ENTREGA", id, null, null);
        }
        return true;
    }

    // ── Público por token ────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Optional<RutaPublica> verPorToken(String token) {
        return rutaActiva(token).map(r -> {
            Map<Long, CobroQrPublico> qr = cobrosQrDe(r);
            return new RutaPublica(r.getNombreRepartidor(), r.getCreadaEn().toLocalDate(),
                r.getParadas().stream().map(p -> paradaPublica(p, qr.get(p.getPedido().getId()))).toList());
        });
    }

    /** M-QR: el QR abierto o pagado de cada parada de la ruta (pagado gana). Sin repositorio, ninguno. */
    private Map<Long, CobroQrPublico> cobrosQrDe(RutaEntrega r) {
        if (cobrosQr == null || r.getParadas().isEmpty()) return Map.of();
        List<Long> ids = r.getParadas().stream().map(p -> p.getPedido().getId()).toList();
        Map<Long, CobroQrPublico> porPedido = new java.util.HashMap<>();
        for (CobroQrParada c : cobrosQr.findByPedidoIdInAndEstadoIn(ids, List.of(CobroQrParada.CREADO, CobroQrParada.PAGADO))) {
            if (CobroQrParada.PAGADO.equals(c.getEstado())) {
                porPedido.put(c.getPedidoId(), new CobroQrPublico(CobroQrPublico.PAGADO, null, c.getMontoCrc(), null));
            } else {
                porPedido.putIfAbsent(c.getPedidoId(), vistaAbierta(c));
            }
        }
        return porPedido;
    }

    static CobroQrPublico vistaAbierta(CobroQrParada c) {
        return new CobroQrPublico(CobroQrPublico.ABIERTO, c.getUrl(), c.getMontoCrc(), c.getExpiraEn());
    }

    /** M-QR: 400 si la parada tiene un QR abierto (no se cierra ni se reporta efectivo hasta que se pague o se cancele). */
    private void exigirSinQrAbierto(Long pedidoId) {
        if (cobrosQr != null && cobrosQr.existsByPedidoIdAndEstado(pedidoId, CobroQrParada.CREADO)) {
            throw new IllegalArgumentException(MSG_QR_ABIERTO);
        }
    }

    /** @return false si el token o la parada no valen (404 idéntico). Repetirlo sobre una parada entregada no cambia nada. */
    @Transactional
    public boolean marcarEntregado(String token, Long pedidoId, Integer efectivoRecibido) {
        Optional<RutaEntregaPedido> parada = paradaDeToken(token, pedidoId);
        if (parada.isEmpty()) return false;
        RutaEntregaPedido p = parada.get();
        if (RutaEntregaPedido.ENTREGADO.equals(p.getResultado())) return true;
        if (efectivoRecibido != null && (efectivoRecibido < 0 || efectivoRecibido > MAX_EFECTIVO)) {
            throw new IllegalArgumentException("El efectivo recibido no es válido.");
        }
        Pedido pedido = pedidoRepository.findById(pedidoId).orElse(null);
        if (pedido == null) return false;
        exigirSinQrAbierto(pedidoId);
        if (AggregatorService.esContraEntregaEnvioNormal(pedido) && !despachoVerificador.pagoVerificado(pedido)) {
            // S-041: el mensajero cobra al entregar; el efectivo lo confirma después el ADMIN (eso acredita al negocio).
            pedidoService.entregarContraEntregaPorRepartidor(pedidoId);
            // M-QR: se vuelve a mirar con el pedido ya bloqueado (FOR UPDATE en PedidoService, misma transacción): si
            // en el medio se creó un QR, la excepción revierte la entrega.
            exigirSinQrAbierto(pedidoId);
        } else {
            // Pago ya verificado (p. ej. tarjeta): sigue la máquina de estados normal (despachado y luego entregado).
            if (!Constants.PEDIDO_ENVIADO.equals(PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido()))) {
                pedidoService.cambiarEstado(pedidoId, Constants.PEDIDO_ENVIADO, null);
            }
            pedidoService.cambiarEstado(pedidoId, Constants.PEDIDO_ENTREGADO, null);
        }
        p.setResultado(RutaEntregaPedido.ENTREGADO);
        p.setEfectivoReportado(efectivoRecibido);
        p.setMotivo(null);
        p.setActualizadoEn(ahora());
        // p es una entidad gestionada: los cambios se guardan al cerrar la transacción
        return true;
    }

    /** @return false si el token o la parada no valen (404 idéntico). El pedido no cambia de estado. */
    @Transactional
    public boolean marcarNoEntregado(String token, Long pedidoId, String motivo) {
        Optional<RutaEntregaPedido> parada = paradaDeToken(token, pedidoId);
        if (parada.isEmpty()) return false;
        String limpio = motivo == null ? "" : motivo.trim();
        if (limpio.isEmpty() || limpio.length() > MAX_MOTIVO) {
            throw new IllegalArgumentException("Escribí el motivo (máximo 200 caracteres).");
        }
        RutaEntregaPedido p = parada.get();
        if (RutaEntregaPedido.ENTREGADO.equals(p.getResultado())) {
            throw new IllegalArgumentException("Esta parada ya está marcada como entregada.");
        }
        exigirSinQrAbierto(pedidoId);
        p.setResultado(RutaEntregaPedido.NO_ENTREGADO);
        p.setMotivo(limpio);
        p.setActualizadoEn(ahora());
        // p es una entidad gestionada: los cambios se guardan al cerrar la transacción
        return true;
    }

    // ── Apoyo ────────────────────────────────────────────────────────────────────────────────

    private Optional<RutaEntrega> rutaActiva(String token) {
        if (token == null || token.isBlank() || token.length() > 100) return Optional.empty();
        LocalDateTime ahora = ahora();
        return rutaRepository.findByTokenHash(hash(token)).filter(r -> r.activaEn(ahora));
    }

    /**
     * M-QR: la parada del pedido dentro de la ruta del token, solo si la ruta está activa (no revocada ni vencida).
     * Vacío si el token no vale o el pedido no es de esa ruta. Corre en la transacción de quien llama.
     */
    Optional<RutaEntregaPedido> paradaActiva(String token, Long pedidoId) {
        return paradaDeToken(token, pedidoId);
    }

    private Optional<RutaEntregaPedido> paradaDeToken(String token, Long pedidoId) {
        if (pedidoId == null) return Optional.empty();
        return rutaActiva(token).flatMap(r -> paradaRepository.deRuta(r.getId(), pedidoId));
    }

    private ParadaPublica paradaPublica(RutaEntregaPedido parada, CobroQrPublico qr) {
        Pedido p = parada.getPedido();
        return new ParadaPublica(p.getId(), p.getNumeroPedido(), parada.getOrden(), parada.getResultado(),
            comprador(p), new Direccion(p.getDireccionEntrega()), negocio(p), cobrarEfectivo(p), qr);
    }

    private static Comprador comprador(Pedido p) {
        Usuario u = p.getUsuarioFinal();
        // S-044: en la tienda pública el usuario es un «invitado» genérico; el nombre real viene en clienteNombre.
        boolean hayNombreCliente = p.getClienteNombre() != null && !p.getClienteNombre().isBlank();
        String nombre = hayNombreCliente ? p.getClienteNombre().trim() : u == null ? null
            : (Objects.toString(u.getNombre(), "") + " " + Objects.toString(u.getApellidoPaterno(), "")).trim();
        String telefono = !p.contactoEscritoPorInvitado() && u != null && u.getTelefono() != null && !u.getTelefono().isBlank()
            ? u.getTelefono() : p.getClienteTel();
        return new Comprador(nombre, telefono);
    }

    private static Negocio negocio(Pedido p) {
        Empresa e = p.getEmpresa();
        Bodega b = p.getBodega();
        String nombre = e == null ? null
            : (e.getNombreComercial() != null && !e.getNombreComercial().isBlank() ? e.getNombreComercial()
                : e.getNombreEmpresa());
        String telefono = b != null && b.getTelefono() != null && !b.getTelefono().isBlank()
            ? b.getTelefono() : (e == null ? null : e.getTelefonoEmpresa());
        return new Negocio(nombre, telefono, b == null ? null : b.getDireccionExacta());
    }

    /** Lo que el repartidor cobra en efectivo: 0 si el pedido ya tiene el pago verificado (p. ej. tarjeta). */
    long cobrarEfectivo(Pedido p) {
        if (!AggregatorService.esContraEntregaEnvioNormal(p) || despachoVerificador.pagoVerificado(p)) return 0;
        return contraEntregaPolitica.montoAlEntregar(p.getMetodoEnvio(),
            p.getTotalPedido() == null ? 0 : p.getTotalPedido(), p.getCostoEnvio() == null ? 0 : p.getCostoEnvio());
    }

    /** S-043: contra entrega de Envío Normal cuyo efectivo ya confirmó el ADMIN (hay pago verificado). */
    boolean efectivoConfirmado(Pedido p) {
        return AggregatorService.esContraEntregaEnvioNormal(p) && despachoVerificador.pagoVerificado(p);
    }

    private void validarRepartible(Pedido p) {
        if (!ContraEntregaPolitica.esEnvioNormal(p.getMetodoEnvio())) {
            throw new IllegalArgumentException("El pedido " + p.getId() + " no es de envío a domicilio.");
        }
        String estado = PedidoEstadoMaquina.normalizarActual(p.getEstadoPedido());
        boolean cobrable = AggregatorService.esContraEntregaEnvioNormal(p) || despachoVerificador.pagoVerificado(p);
        if (!ESTADOS_DESPACHABLES.contains(estado) || !cobrable) {
            throw new IllegalArgumentException("El pedido " + p.getId() + " no se puede despachar.");
        }
    }

    private void exigirAdminPlataforma() {
        if (!companyScope.isAdminIT() || companyScope.isImpersonating()) {
            throw new AccessDeniedException("Solo el admin de plataforma, sin sesión de soporte.");
        }
    }

    private static String estado(RutaEntrega r, LocalDateTime ahora) {
        if (r.isRevocada()) return "REVOCADA";
        return r.activaEn(ahora) ? "ACTIVA" : "VENCIDA";
    }

    private static List<Long> idsUnicos(List<Long> pedidoIds) {
        if (pedidoIds == null || pedidoIds.isEmpty()) throw new IllegalArgumentException("Elegí al menos un pedido.");
        LinkedHashSet<Long> unicos = new LinkedHashSet<>();
        for (Long id : pedidoIds) {
            if (id == null) throw new IllegalArgumentException("Hay un pedido sin id.");
            unicos.add(id);
        }
        if (unicos.size() > MAX_PEDIDOS) throw new IllegalArgumentException("Una ruta lleva como máximo 50 pedidos.");
        return new ArrayList<>(unicos);
    }

    /** Solo dígitos; 8 dígitos (Costa Rica) llevan el 506 delante para wa.me. */
    static String telefonoWhatsapp(String telefono) {
        String digitos = telefono == null ? "" : telefono.replaceAll("\\D", "");
        if (digitos.length() == 8) digitos = "506" + digitos;
        if (digitos.length() < 8 || digitos.length() > 15) {
            throw new IllegalArgumentException("El WhatsApp del repartidor no es válido.");
        }
        return digitos;
    }

    static String nuevoToken() {
        byte[] bytes = new byte[BYTES_TOKEN];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(Constants.ZONA_CR);
    }
}
