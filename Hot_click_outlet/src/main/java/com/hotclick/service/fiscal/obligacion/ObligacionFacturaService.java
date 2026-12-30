package com.hotclick.service.fiscal.obligacion;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.EnlacePagoOnvo;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.model.Pedido;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.EnlacePagoOnvoRepository;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.SupabaseStorageService;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioCalculo;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioXmlValidador;
import com.hotclick.service.onvo.cuenta.EnlacePagoOnvoService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Obligación de factura por pedido (V299): el comprador pide la factura hasta 2 días después de la entrega; el negocio
 * tiene 15 días para subir el XML; si no, debe el recargo (enlace de pago). Todo detrás del interruptor
 * {@code factura_recargo_enabled} (apagado por defecto). Las transiciones del ciclo diario viven en
 * {@link ObligacionFacturaCiclo}; acá están las que dispara una persona o un evento.
 */
@Service
public class ObligacionFacturaService {

    private static final Logger log = LoggerFactory.getLogger(ObligacionFacturaService.class);

    static final int MAX_SUBIDAS_DIA = 10;
    static final int VENTANA_SEG = 24 * 60 * 60;
    private static final Pattern CORREO = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,120}\\.[^@\\s]{2,}$");
    private static final Set<String> SUBIBLES = Set.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.VENCIDA,
        ObligacionFacturaPedido.SUSPENDIDA, ObligacionFacturaPedido.RECARGO_PAGADO);

    /** Conflicto de negocio (409). */
    public static class ConflictoObligacionException extends IllegalStateException {
        public ConflictoObligacionException(String m) { super(m); }
    }

    /** Estado de la factura de un pedido para el comprador. */
    public record Elegibilidad(boolean disponible, boolean puedePedir, String motivo, LocalDateTime hasta, String estado) {}

    public record ResultadoXml(boolean aceptada, List<String> errores, List<String> avisos, String estado) {}

    private final ObligacionFacturaPedidoRepository repo;
    private final ObligacionFacturaAcceso datos;
    private final PedidoRepository pedidos;
    private final EmpresaRepository empresas;
    private final ConfiguracionFiscalService config;
    private final EnlacePagoOnvoRepository enlaceRepo;
    private final SuspensionFacturaService suspension;
    private final ObligacionFacturaAvisos avisos;
    private final AuditoriaAdminRegistroService auditoria;
    private final Clock clock;

    @Autowired(required = false) private FacturaNegocioXmlValidador validador;
    @Autowired(required = false) private SupabaseStorageService storage;
    @Autowired(required = false) private RateLimiter rateLimiter;
    @Autowired(required = false) private EnlacePagoOnvoService enlaces;

    @Autowired
    public ObligacionFacturaService(ObligacionFacturaPedidoRepository repo, PedidoRepository pedidos, EmpresaRepository empresas,
                                    ConfiguracionFiscalService config, EnlacePagoOnvoRepository enlaceRepo,
                                    SuspensionFacturaService suspension, ObligacionFacturaAvisos avisos,
                                    AuditoriaAdminRegistroService auditoria) {
        this(repo, pedidos, empresas, config, enlaceRepo, suspension, avisos, auditoria, Clock.system(Constants.ZONA_CR));
    }

    public ObligacionFacturaService(ObligacionFacturaPedidoRepository repo, PedidoRepository pedidos, EmpresaRepository empresas,
                                    ConfiguracionFiscalService config, EnlacePagoOnvoRepository enlaceRepo,
                                    SuspensionFacturaService suspension, ObligacionFacturaAvisos avisos,
                                    AuditoriaAdminRegistroService auditoria, Clock clock) {
        this.repo = repo;
        this.datos = new ObligacionFacturaAcceso(repo);
        this.pedidos = pedidos;
        this.empresas = empresas;
        this.config = config;
        this.enlaceRepo = enlaceRepo;
        this.suspension = suspension;
        this.avisos = avisos;
        this.auditoria = auditoria;
        this.clock = clock;
    }

    void setDependenciasParaTest(FacturaNegocioXmlValidador v, SupabaseStorageService s, RateLimiter r, EnlacePagoOnvoService e) {
        this.validador = v; this.storage = s; this.rateLimiter = r; this.enlaces = e;
    }

    public LocalDateTime ahora() { return LocalDateTime.now(clock); }

    // ───────────────────────── Comprador ─────────────────────────

    @Transactional(readOnly = true)
    public Elegibilidad elegibilidad(Long pedidoId, Long usuarioId) {
        if (!config.facturaRecargoActivo()) return new Elegibilidad(false, false, "NO_DISPONIBLE", null, null);
        Pedido p = pedidoDelComprador(pedidoId, usuarioId);
        Optional<ObligacionFacturaPedido> ya = repo.findByPedidoId(p.getId());
        if (ya.isPresent()) return new Elegibilidad(true, false, "YA_SOLICITADA", null, ya.get().getEstado());
        String motivo = motivoNoElegible(p, ahora());
        return new Elegibilidad(true, motivo == null, motivo, ObligacionFacturaCalculo.finVentana(p.getFechaEntregaReal()), null);
    }

    /** null si el pedido puede pedir factura ahora; si no, el código del motivo. */
    String motivoNoElegible(Pedido p, LocalDateTime ahora) {
        String estado = p.getEstadoPedido();
        if (!Constants.PEDIDO_ENTREGADO.equals(estado) && !Constants.PEDIDO_COMPLETADO.equals(estado)) return "NO_ENTREGADO";
        if (p.isEsPrueba() || p.getEmpresaId() == null || AggregatorService.esEfectivoPos(p)) return "NO_APLICA";
        if (p.getFechaEntregaReal() == null || !ObligacionFacturaCalculo.dentroDeVentana(p.getFechaEntregaReal(), ahora)) {
            return "VENTANA_CERRADA";
        }
        return null;
    }

    /** Idempotente: si ya hay solicitud para el pedido, la devuelve sin crear otra. */
    @Transactional
    public ObligacionFacturaPedido solicitar(Long pedidoId, Long usuarioId, String cedula, String nombre, String correo) {
        if (!config.facturaRecargoActivo()) throw new ConflictoObligacionException("La factura electrónica por pedido todavía no está disponible.");
        Pedido p = pedidoDelComprador(pedidoId, usuarioId);
        Optional<ObligacionFacturaPedido> ya = repo.findByPedidoId(p.getId());
        if (ya.isPresent()) return ya.get();
        LocalDateTime ahora = ahora();
        String motivo = motivoNoElegible(p, ahora);
        if (motivo != null) throw new ConflictoObligacionException(textoMotivo(motivo));
        String ced = cedula == null ? "" : cedula.replaceAll("[^0-9]", "");
        String nom = nombre == null ? "" : nombre.trim();
        String cor = correo == null ? "" : correo.trim();
        if (ced.length() < 9 || ced.length() > 12) throw new IllegalArgumentException("Revisá la cédula.");
        if (nom.length() < 2 || nom.length() > 150) throw new IllegalArgumentException("Escribí el nombre completo.");
        if (!CORREO.matcher(cor).matches() || cor.length() > 150) throw new IllegalArgumentException("Revisá el correo.");
        Empresa e = empresas.findById(p.getEmpresaId()).orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
        boolean negocioFactura = FacturaNegocioCalculo.leCorrespondeFacturar(e.getSituacionFiscal(), e.isFiscalVerificado());
        ObligacionFacturaPedido o = new ObligacionFacturaPedido();
        o.setPedidoId(p.getId());
        o.setEmpresaId(e.getId());
        o.setModalidad(negocioFactura ? ObligacionFacturaPedido.MOD_NEGOCIO : ObligacionFacturaPedido.MOD_HOTCLICK);
        // Si el negocio no puede emitir, la factura la emite HotClick por él: esa emisión todavía no existe en el código.
        o.setEstado(negocioFactura ? ObligacionFacturaPedido.SOLICITADA : ObligacionFacturaPedido.PENDIENTE_EMISION_HOTCLICK);
        o.setReceptorCedula(ced);
        o.setReceptorNombre(nom);
        o.setReceptorCorreo(cor);
        o.setSolicitadaEn(ahora);
        o.setFechaLimite(ObligacionFacturaCalculo.fechaLimite(ahora));
        boolean creada = repo.insertarSiNoExiste(o) == 1;
        o = repo.findByPedidoId(p.getId()).orElseThrow(() ->
            new ConflictoObligacionException("Tu solicitud se está procesando. Recargá la página para ver el estado."));
        if (!creada) return o; // otra solicitud simultánea ganó: misma respuesta, sin repetir auditoría ni aviso
        auditoria.registrar("FACTURA_PEDIDO_SOLICITADA", "OBLIGACION_FACTURA", o.getId(), e.getId(), o.getModalidad());
        if (negocioFactura) avisos.solicitada(o, p.getNumeroPedido());
        return o;
    }

    private Pedido pedidoDelComprador(Long pedidoId, Long usuarioId) {
        Pedido p = pedidos.findById(pedidoId).orElse(null);
        // Mismo 404 para pedido inexistente o ajeno: no se revela cuáles existen.
        if (p == null || usuarioId == null || p.getUsuarioFinal() == null || !usuarioId.equals(p.getUsuarioFinal().getId())) {
            throw new RecursoNoEncontradoException("Pedido no encontrado");
        }
        return p;
    }

    static String textoMotivo(String codigo) {
        return switch (codigo) {
            case "NO_ENTREGADO" -> "Podés pedir la factura cuando el pedido esté entregado.";
            case "VENTANA_CERRADA" -> "Pasaron más de 2 días desde la entrega: ya no se puede pedir la factura.";
            default -> "Este pedido no admite factura electrónica.";
        };
    }

    // ───────────────────────── Negocio ─────────────────────────

    @Transactional(readOnly = true)
    public List<ObligacionFacturaPedido> deLaEmpresa(Long empresaId) {
        return repo.findByEmpresaIdOrderBySolicitadaEnDesc(empresaId, org.springframework.data.domain.PageRequest.of(0, 100));
    }

    /** Sube el XML de la factura del pedido. Sin @Transactional: el archivo va al almacenamiento antes de la base. */
    public ResultadoXml subirXml(Long empresaId, Long obligacionId, byte[] xml) {
        ObligacionFacturaPedido o = repo.findByIdAndEmpresaId(obligacionId, empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Factura no encontrada"));
        if (ObligacionFacturaPedido.CUMPLIDA.equals(o.getEstado())) throw new ConflictoObligacionException("Esta factura ya fue recibida.");
        if (!SUBIBLES.contains(o.getEstado())) throw new ConflictoObligacionException("Esta factura ya no se puede subir.");
        if (o.getXmlPath() != null) throw new ConflictoObligacionException("Esta factura ya fue recibida.");
        Empresa e = empresas.findById(empresaId).orElseThrow(() -> new RecursoNoEncontradoException("Factura no encontrada"));
        Pedido p = pedidos.findById(o.getPedidoId()).orElseThrow(() -> new RecursoNoEncontradoException("Factura no encontrada"));
        if (rateLimiter != null && !rateLimiter.tryAcquireEstricto("empresa:" + empresaId + ":factura-pedido:xml", MAX_SUBIDAS_DIA, VENTANA_SEG)) {
            throw new ConflictoObligacionException("Ya subiste varias facturas hoy. Intentá de nuevo mañana.");
        }
        long total = p.getTotalPedido() == null ? 0L : p.getTotalPedido();
        LocalDate desde = p.getFechaEntregaReal() != null ? p.getFechaEntregaReal() : o.getSolicitadaEn().toLocalDate();
        FacturaNegocioXmlValidador.Resultado r = validador.validar(xml, new FacturaNegocioXmlValidador.Esperado(
            e.getCedulaFiscal(), o.getReceptorCedula(), total, config.reglasFactura().toleranciaCrc(),
            clave -> repo.existsByClaveXmlAndIdNot(clave, obligacionId), desde, LocalDate.now(clock)));
        List<String> errores = new ArrayList<>();
        for (String er : r.errores()) {
            // Acá el receptor es el comprador que pidió la factura, no HotClick.
            errores.add(er.contains("nombre de HotClick") ? "La factura tiene que ir a nombre del comprador que la pidió: la cédula del receptor no coincide con la de la solicitud." : er);
        }
        if (!errores.isEmpty()) return new ResultadoXml(false, errores, r.avisos(), o.getEstado());
        String key = "facturas-pedido/" + empresaId + "/" + o.getId() + "-" + System.currentTimeMillis() + ".xml";
        String path;
        try {
            path = storage.subirXmlPrivado(xml, key);
        } catch (RuntimeException ex) {
            log.error("[factura-pedido] no se pudo guardar el XML: {}", ex.getClass().getSimpleName());
            throw new ConflictoObligacionException("No pudimos guardar el archivo. Intentá de nuevo en unos minutos.");
        }
        LocalDateTime ahora = ahora();
        o.setXmlPath(path);
        o.setClaveXml(r.clave());
        o.setCumplidaEn(ahora);
        // Con el plazo vencido el recargo se mantiene hasta pagarse: el XML tardío solo queda registrado.
        if (ObligacionFacturaPedido.SOLICITADA.equals(o.getEstado())) o.setEstado(ObligacionFacturaPedido.CUMPLIDA);
        o.setActualizadoEn(ahora);
        try {
            o = repo.saveAndFlush(o);
        } catch (DataIntegrityViolationException | org.springframework.orm.ObjectOptimisticLockingFailureException ex) {
            try { storage.eliminarPrivado(path); } catch (RuntimeException ignored) { /* huérfano */ }
            throw new ConflictoObligacionException("Otra subida de esta factura se procesó al mismo tiempo. Recargá y revisá el estado.");
        }
        auditoria.registrar("FACTURA_PEDIDO_XML", "OBLIGACION_FACTURA", o.getId(), empresaId, o.getEstado());
        return new ResultadoXml(true, List.of(), r.avisos(), o.getEstado());
    }

    // ───────────────────────── Eventos y anulación ─────────────────────────

    /** Reembolso o cancelación del pedido: anula la obligación si el recargo todavía no se pagó. Nunca lanza. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public boolean anularPorPedido(Long pedidoId, String motivo) {
        try {
            ObligacionFacturaPedido o = repo.findByPedidoId(pedidoId).orElse(null);
            if (o == null) return false;
            if (ObligacionFacturaPedido.RECARGO_PAGADO.equals(o.getEstado())) {
                avisos.alertaAdmin("reembolso de un pedido cuyo recargo ya se pagó (obligación " + o.getId()
                    + "): decidir si se devuelve el recargo");
                return false;
            }
            if (!ObligacionFacturaPedido.ANULABLES.contains(o.getEstado())) return false;
            LocalDateTime ahora = ahora();
            Long enlaceId = o.getEnlacePagoId();
            o.setEstado(ObligacionFacturaPedido.ANULADA);
            o.setAnuladaEn(ahora);
            o.setAnuladaMotivo(motivo == null ? null : motivo.substring(0, Math.min(60, motivo.length())));
            o.setActualizadoEn(ahora);
            datos.guardar(o);
            if (enlaceId != null) invalidarEnlace(enlaceId, o.getId());
            reactivarSiCorresponde(o.getEmpresaId());
            auditoria.registrar("FACTURA_PEDIDO_ANULADA", "OBLIGACION_FACTURA", o.getId(), o.getEmpresaId(), motivo);
            return true;
        } catch (RuntimeException e) {
            log.warn("[factura-pedido] no se pudo anular la obligación del pedido {}: {}", pedidoId, e.getClass().getSimpleName());
            return false;
        }
    }

    /** El enlace consolidado ya no refleja el monto: se cancela y las demás obligaciones lo regeneran en el próximo ciclo. */
    private void invalidarEnlace(Long enlaceId, Long obligacionAnulada) {
        for (ObligacionFacturaPedido otra : repo.findByEnlacePagoId(enlaceId)) {
            if (!otra.getId().equals(obligacionAnulada) && otra.porPagar()) {
                otra.asignarEnlace(null);
                datos.guardar(otra);
            }
        }
        try {
            if (enlaces != null) enlaces.cancelar(enlaceId);
        } catch (RuntimeException ex) {
            avisos.alertaAdmin("no se pudo cancelar el enlace de pago " + enlaceId
                + " de una obligación anulada; revisalo a mano (" + ex.getClass().getSimpleName() + ")");
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void alPagarseEnlace(EnlacePagoPagadoEvent evento) {
        if (evento == null || evento.enlaceId() == null) return;
        try {
            onEnlacePagado(evento.enlaceId());
        } catch (RuntimeException e) {
            // El job diario lo reconcilia: acá no se hace fallar el webhook.
            log.warn("[factura-pedido] no se pudo cerrar el recargo del enlace {}: {}", evento.enlaceId(), e.getClass().getSimpleName());
        }
    }

    /**
     * Pago confirmado: las obligaciones del enlace pasan a RECARGO_PAGADO y el negocio se reactiva. Idempotente.
     * Si el enlace ya no estaba vinculado (se canceló o desvinculó y se pagó igual) se busca en el historial: se aplica a
     * lo que siga pendiente de ese negocio si alcanza, y si no se alerta al admin para devolver el dinero.
     */
    @Transactional
    public int onEnlacePagado(Long enlaceId) {
        LocalDateTime ahora = ahora();
        List<ObligacionFacturaPedido> vinculadas = repo.findByEnlacePagoId(enlaceId);
        boolean huerfano = vinculadas.isEmpty();
        if (huerfano) {
            vinculadas = repo.findByEnlacesPreviosContaining("," + enlaceId + ",");
            if (vinculadas.isEmpty()) return 0; // no es un enlace de recargo
        }
        long monto = enlaceRepo.findById(enlaceId).map(EnlacePagoOnvo::getMontoCrc).map(Integer::longValue).orElse(0L);
        if (huerfano) {
            Long empresaId = vinculadas.get(0).getEmpresaId();
            List<ObligacionFacturaPedido> pendientes = repo.findByEmpresaIdAndEstadoIn(empresaId, ObligacionFacturaPedido.POR_PAGAR);
            long debido = pendientes.stream().mapToLong(o -> o.getRecargoCrc() == null ? 0L : o.getRecargoCrc()).sum();
            if (pendientes.isEmpty() || monto < debido) {
                avisos.alertaAdmin("se pagó el enlace " + enlaceId + " (₡" + monto + ") de la empresa " + empresaId
                    + " pero ya no corresponde a una obligación pendiente" + (pendientes.isEmpty() ? "" : " o no cubre lo debido (₡" + debido + ")")
                    + ": revisalo y devolvé el dinero si hace falta");
                return 0;
            }
            vinculadas = pendientes;
        }
        int n = 0;
        Long empresaId = null;
        for (ObligacionFacturaPedido o : vinculadas) {
            if (!o.porPagar()) continue;
            o.setEstado(ObligacionFacturaPedido.RECARGO_PAGADO);
            o.setRecargoPagadoEn(ahora);
            o.setActualizadoEn(ahora);
            datos.guardar(o);
            auditoria.registrar("FACTURA_PEDIDO_RECARGO_PAGADO", "OBLIGACION_FACTURA", o.getId(), o.getEmpresaId(), huerfano ? "enlace-previo" : "enlace");
            empresaId = o.getEmpresaId();
            n++;
        }
        if (empresaId != null && reactivarSiCorresponde(empresaId)) {
            ObligacionFacturaPedido ultima = vinculadas.get(0);
            avisos.reactivado(ultima, "");
        }
        return n;
    }

    /**
     * Conciliación diaria (corre aunque el interruptor esté apagado): un negocio marcado como suspendido por factura que ya
     * no tiene ninguna obligación SUSPENDIDA se reactiva. Cubre la carrera entre el job y un pago.
     */
    public int reconciliarSuspensiones() {
        int n = 0;
        try {
            // Dos consultas en lote: marcados como suspendidos menos los que todavía tienen una obligación SUSPENDIDA.
            java.util.Set<Long> conSuspendida = new java.util.HashSet<>(repo.empresasConEstado(List.of(ObligacionFacturaPedido.SUSPENDIDA)));
            for (Long id : empresas.findIdsSuspendidosFactura()) {
                if (conSuspendida.contains(id)) continue;
                try {
                    if (suspension.reactivar(id)) n++;
                } catch (RuntimeException e) {
                    log.warn("[factura-pedido] no se pudo reconciliar la empresa {}: {}", id, e.getClass().getSimpleName());
                }
            }
        } catch (RuntimeException e) {
            log.warn("[factura-pedido] conciliación de suspensiones falló: {}", e.getClass().getSimpleName());
        }
        return n;
    }

    /** Reactiva al negocio si ya no le queda ninguna obligación SUSPENDIDA. */
    @Transactional
    public boolean reactivarSiCorresponde(Long empresaId) {
        boolean quedan = !repo.findByEmpresaIdAndEstadoIn(empresaId, List.of(ObligacionFacturaPedido.SUSPENDIDA)).isEmpty();
        return !quedan && suspension.reactivar(empresaId);
    }

    // ───────────────────────── Admin ─────────────────────────

    @Transactional
    public ObligacionFacturaPedido marcarContactado(Long obligacionId, String nota) {
        ObligacionFacturaPedido o = repo.findById(obligacionId).orElseThrow(() -> new RecursoNoEncontradoException("Obligación no encontrada"));
        o.setContactado(true);
        o.setContactadoEn(ahora());
        String n = nota == null ? null : nota.trim();
        o.setContactoNota(n == null || n.isEmpty() ? null : n.substring(0, Math.min(500, n.length())));
        o.setActualizadoEn(ahora());
        auditoria.registrarSiAdmin("FACTURA_PEDIDO_CONTACTADO", "OBLIGACION_FACTURA", o.getId(), o.getEmpresaId(), "contactado");
        return datos.guardar(o);
    }

    /** Admin: anula una obligación a mano (p. ej. reembolso o acuerdo posterior a la entrega). Motivo obligatorio; idempotente. */
    public ObligacionFacturaPedido anularAdmin(Long obligacionId, String motivo) {
        String m = motivo == null ? "" : motivo.trim();
        if (m.length() < 5) throw new IllegalArgumentException("El motivo es obligatorio (mínimo 5 caracteres).");
        ObligacionFacturaPedido o = repo.findById(obligacionId).orElseThrow(() -> new RecursoNoEncontradoException("Obligación no encontrada"));
        if (ObligacionFacturaPedido.ANULADA.equals(o.getEstado())) return o;
        if (ObligacionFacturaPedido.RECARGO_PAGADO.equals(o.getEstado())) {
            throw new ConflictoObligacionException("El recargo ya se pagó: no se anula. Si hay que devolverlo, hacelo por ONVO y dejá constancia.");
        }
        if (!ObligacionFacturaPedido.ANULABLES.contains(o.getEstado())) throw new ConflictoObligacionException("Esta obligación ya está cerrada.");
        if (!anularPorPedido(o.getPedidoId(), "ADMIN")) throw new ConflictoObligacionException("No se pudo anular; revisá el estado e intentá de nuevo.");
        auditoria.registrarSiAdmin("FACTURA_PEDIDO_ANULADA_ADMIN", "OBLIGACION_FACTURA", obligacionId, o.getEmpresaId(), m.substring(0, Math.min(300, m.length())));
        return repo.findById(obligacionId).orElse(o);
    }

    /** Admin: levanta la suspensión de un negocio sin tocar las obligaciones (deja de bloquear tienda y caja). Motivo obligatorio; idempotente. */
    public boolean levantarSuspension(Long empresaId, String motivo) {
        String m = motivo == null ? "" : motivo.trim();
        if (m.length() < 5) throw new IllegalArgumentException("El motivo es obligatorio (mínimo 5 caracteres).");
        if (empresas.findById(empresaId).isEmpty()) throw new RecursoNoEncontradoException("Negocio no encontrado");
        boolean hecho = suspension.reactivar(empresaId);
        auditoria.registrarSiAdmin("FACTURA_PEDIDO_SUSPENSION_LEVANTADA", "EMPRESA", empresaId, empresaId,
            (hecho ? "levantada: " : "ya estaba activa: ") + m.substring(0, Math.min(300, m.length())));
        return hecho;
    }

    public Optional<EnlacePagoOnvo> enlaceDe(ObligacionFacturaPedido o) {
        return o.getEnlacePagoId() == null ? Optional.empty() : enlaceRepo.findById(o.getEnlacePagoId());
    }
}
