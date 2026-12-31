package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.EnlacePagoOnvo;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.model.Pedido;
import com.hotclick.repository.EnlacePagoOnvoRepository;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.service.onvo.cuenta.EnlacePagoOnvoService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Ciclo diario automático de la obligación de factura (sin pasos manuales, salvo el contacto humano a los 10 días de
 * suspensión): recordatorios 5/10/14, vencimiento a los 15 días, enlace de pago consolidado por negocio, suspensión a
 * los 5 días del aviso del enlace, marca «a contactar» a los 10 días de suspensión y conciliación de pagos.
 *
 * <p>Idempotente: cada paso mira el estado y una marca de tiempo, así que correrlo dos veces seguidas no repite nada.
 * Si falla el enlace (ONVO caído, interruptor de enlaces apagado, monto bajo el mínimo) NO se suspende a nadie: la
 * suspensión solo cuenta días desde que el enlace existe y se avisó al negocio. Todo detrás de {@code factura_recargo_enabled}.
 */
@Component
public class ObligacionFacturaCiclo {

    private static final Logger log = LoggerFactory.getLogger(ObligacionFacturaCiclo.class);
    static final int LOTE = 200;
    static final int HORAS_ENTRE_ALERTAS = 24;

    public record Resumen(boolean encendido, int recordatorios, int vencidas, int enlaces, int pagadas, int suspendidas, int aContactar) {
        static Resumen apagado(int pagadas) { return new Resumen(false, 0, 0, 0, pagadas, 0, 0); }
    }

    private final ObligacionFacturaPedidoRepository repo;
    private final ObligacionFacturaAcceso datos;
    private final PedidoRepository pedidos;
    private final EnlacePagoOnvoRepository enlaceRepo;
    private final ConfiguracionFiscalService config;
    private final ObligacionFacturaService servicio;
    private final SuspensionFacturaService suspension;
    private final ObligacionFacturaAvisos avisos;
    private final AuditoriaAdminRegistroService auditoria;
    private final Clock clock;
    @Autowired(required = false) private EnlacePagoOnvoService enlaces;

    @Autowired
    public ObligacionFacturaCiclo(ObligacionFacturaPedidoRepository repo, PedidoRepository pedidos, EnlacePagoOnvoRepository enlaceRepo,
                                  ConfiguracionFiscalService config, ObligacionFacturaService servicio,
                                  SuspensionFacturaService suspension, ObligacionFacturaAvisos avisos,
                                  AuditoriaAdminRegistroService auditoria) {
        this(repo, pedidos, enlaceRepo, config, servicio, suspension, avisos, auditoria, Clock.system(Constants.ZONA_CR));
    }

    public ObligacionFacturaCiclo(ObligacionFacturaPedidoRepository repo, PedidoRepository pedidos, EnlacePagoOnvoRepository enlaceRepo,
                                  ConfiguracionFiscalService config, ObligacionFacturaService servicio,
                                  SuspensionFacturaService suspension, ObligacionFacturaAvisos avisos,
                                  AuditoriaAdminRegistroService auditoria, Clock clock) {
        this.repo = repo;
        this.datos = new ObligacionFacturaAcceso(repo);
        this.pedidos = pedidos;
        this.enlaceRepo = enlaceRepo;
        this.config = config;
        this.servicio = servicio;
        this.suspension = suspension;
        this.avisos = avisos;
        this.auditoria = auditoria;
        this.clock = clock;
    }

    void setEnlacesParaTest(EnlacePagoOnvoService e) { this.enlaces = e; }

    public Resumen ejecutar() {
        if (!config.facturaRecargoActivo()) {
            // Apagar el interruptor no congela a nadie: sigue conciliando pagos y reactivando, pero no genera recargos ni suspensiones nuevas.
            int cerradas = conciliarPagos();
            servicio.reconciliarSuspensiones();
            return Resumen.apagado(cerradas);
        }
        LocalDateTime ahora = LocalDateTime.now(clock);
        int recordatorios = 0;
        int vencidas = 0;
        for (ObligacionFacturaPedido o : repo.findByEstadoOrderBySolicitadaEnAsc(ObligacionFacturaPedido.SOLICITADA, PageRequest.of(0, LOTE))) {
            try {
                if (ObligacionFacturaCalculo.vencida(o.getFechaLimite(), ahora)) {
                    if (vencer(o, ahora)) vencidas++;
                } else if (recordar(o, ahora)) {
                    recordatorios++;
                }
            } catch (RuntimeException e) {
                fallo("recordatorio/vencimiento", o, e);
            }
        }
        int pagadas = conciliarPagos();
        int enlacesNuevos = generarEnlaces(ahora);
        avisarEnlacesPendientes(ahora);
        int suspendidas = suspender(ahora);
        int contactar = marcarAContactar(ahora);
        servicio.reconciliarSuspensiones();
        Resumen r = new Resumen(true, recordatorios, vencidas, enlacesNuevos, pagadas, suspendidas, contactar);
        log.info("[factura-pedido] ciclo {}", r);
        return r;
    }

    private void fallo(String paso, ObligacionFacturaPedido o, RuntimeException e) {
        log.warn("[factura-pedido] {} falló para la obligación {}: {}", paso, o.getId(), e.getClass().getSimpleName());
    }

    boolean recordar(ObligacionFacturaPedido o, LocalDateTime ahora) {
        int debido = ObligacionFacturaCalculo.recordatorioDebido(o.getSolicitadaEn(), ahora);
        if (debido == 0) return false;
        boolean yaEnviado = switch (debido) {
            case 5 -> o.getRecordatorio5En() != null;
            case 10 -> o.getRecordatorio10En() != null;
            default -> o.getRecordatorio14En() != null;
        };
        if (yaEnviado) return false;
        // Si el servidor estuvo caído solo sale el más alto; los anteriores quedan marcados para no enviar ráfagas.
        if (debido >= 5 && o.getRecordatorio5En() == null) o.setRecordatorio5En(ahora);
        if (debido >= 10 && o.getRecordatorio10En() == null) o.setRecordatorio10En(ahora);
        if (debido >= 14 && o.getRecordatorio14En() == null) o.setRecordatorio14En(ahora);
        o.setActualizadoEn(ahora);
        datos.guardar(o);
        avisos.recordatorio(o, numero(o), debido);
        return true;
    }

    /** Pasa a VENCIDA fijando el recargo (porcentaje y monto) al momento del vencimiento. */
    boolean vencer(ObligacionFacturaPedido o, LocalDateTime ahora) {
        Pedido p = pedidos.findById(o.getPedidoId()).orElse(null);
        BigDecimal pct = config.reglas().extraNoInscritoPct();
        long monto = ObligacionFacturaCalculo.recargo(p, pct);
        o.setRecargoPct(pct);
        o.setRecargoCrc(monto);
        o.setVencidaEn(ahora);
        o.setActualizadoEn(ahora);
        if (monto <= 0) {
            o.setEstado(ObligacionFacturaPedido.ANULADA);
            o.setAnuladaEn(ahora);
            o.setAnuladaMotivo("SIN_MONTO");
        } else {
            o.setEstado(ObligacionFacturaPedido.VENCIDA);
        }
        datos.guardar(o);
        auditoria.registrar("FACTURA_PEDIDO_VENCIDA", "OBLIGACION_FACTURA", o.getId(), o.getEmpresaId(), "recargo=" + monto);
        return monto > 0;
    }

    /** Cierra como pagadas las obligaciones cuyo enlace ya está PAGADO (por si se perdió el evento) y suelta enlaces muertos. */
    int conciliarPagos() {
        int n = 0;
        for (String estado : List.of(ObligacionFacturaPedido.VENCIDA, ObligacionFacturaPedido.SUSPENDIDA)) {
            for (ObligacionFacturaPedido o : repo.findByEstadoOrderBySolicitadaEnAsc(estado, PageRequest.of(0, LOTE))) {
                if (o.getEnlacePagoId() == null) continue;
                try {
                    EnlacePagoOnvo e = enlaceRepo.findById(o.getEnlacePagoId()).orElse(null);
                    if (e == null) continue;
                    if (EnlacePagoOnvo.PAGADO.equals(e.getEstado())) {
                        n += servicio.onEnlacePagado(e.getId());
                    } else if (EnlacePagoOnvo.EXPIRADO.equals(e.getEstado()) || EnlacePagoOnvo.CANCELADO.equals(e.getEstado())) {
                        o.asignarEnlace(null); // se regenera abajo; el historial del enlace se conserva
                        datos.guardar(o);
                    }
                } catch (RuntimeException ex) {
                    fallo("conciliación", o, ex);
                }
            }
        }
        return n;
    }

    /** Un enlace por negocio con la suma de sus recargos sin enlace. Si falla: reintento en el próximo ciclo y alerta al admin. */
    int generarEnlaces(LocalDateTime ahora) {
        int creados = 0;
        for (Long empresaId : repo.empresasConEstado(ObligacionFacturaPedido.POR_PAGAR)) {
            try {
                if (generarEnlace(empresaId, ahora)) creados++;
            } catch (RuntimeException e) {
                log.warn("[factura-pedido] enlace de la empresa {} falló: {}", empresaId, e.getClass().getSimpleName());
            }
        }
        return creados;
    }

    boolean generarEnlace(Long empresaId, LocalDateTime ahora) {
        List<ObligacionFacturaPedido> sinEnlace = repo.findByEmpresaIdAndEstadoIn(empresaId, ObligacionFacturaPedido.POR_PAGAR).stream()
            .filter(o -> o.getEnlacePagoId() == null).toList();
        if (sinEnlace.isEmpty()) return false;
        long total = sinEnlace.stream().mapToLong(o -> o.getRecargoCrc() == null ? 0L : o.getRecargoCrc()).sum();
        if (total < EnlacePagoOnvoService.MONTO_MIN_CRC) {
            // Bajo el mínimo de ONVO: espera a que se acumule más. No suspende y se ve como «atascado» en el tablero.
            registrarIntento(sinEnlace, ahora, "BAJO_MINIMO", false);
            return false;
        }
        if (enlaces == null || !enlaceRepo.findByEmpresaIdAndEstado(empresaId, EnlacePagoOnvo.CREADO).isEmpty()) {
            registrarIntento(sinEnlace, ahora, enlaces == null ? "SIN_SERVICIO" : "ENLACE_ABIERTO", false);
            return false;
        }
        EnlacePagoOnvo e;
        try {
            if (total > EnlacePagoOnvoService.MONTO_MAX_CRC) throw new IllegalArgumentException("monto sobre el máximo");
            e = enlaces.crear(empresaId, (int) total, "Recargo por factura de pedido sin subir (" + sinEnlace.size() + ")");
        } catch (RuntimeException ex) {
            registrarIntento(sinEnlace, ahora, ex.getClass().getSimpleName(), true);
            return false;
        }
        try {
            for (ObligacionFacturaPedido o : sinEnlace) {
                o.asignarEnlace(e.getId());
                o.setEnlaceIntentos(o.getEnlaceIntentos() + 1);
                o.setEnlaceUltimoIntentoEn(ahora);
                o.setEnlaceUltimoError(null);
                o.setActualizadoEn(ahora);
                datos.guardar(o);
                auditoria.registrar("FACTURA_PEDIDO_ENLACE", "OBLIGACION_FACTURA", o.getId(), empresaId, "enlace=" + e.getId());
            }
        } catch (RuntimeException ex) {
            // No dejar un enlace huérfano que el negocio podría pagar sin que quede registrado.
            try { enlaces.cancelar(e.getId()); } catch (RuntimeException ignored) { /* alerta abajo */ }
            avisos.alertaAdmin("se creó el enlace " + e.getId() + " pero no se pudo guardar en las obligaciones de la empresa " + empresaId
                + "; se intentó cancelarlo (" + ex.getClass().getSimpleName() + ")");
            return false;
        }
        avisarEnlace(sinEnlace, ahora);
        return true;
    }

    /**
     * La cuenta de los 5 días solo empieza con un aviso efectivo (correo o Telegram enviado). Si no salió, se reintenta
     * en el próximo ciclo; mientras tanto el negocio lo ve igual en el banner del panel y no se suspende.
     */
    private void avisarEnlace(List<ObligacionFacturaPedido> lista, LocalDateTime ahora) {
        ObligacionFacturaPedido o = lista.get(0);
        long total = lista.stream().mapToLong(x -> x.getRecargoCrc() == null ? 0L : x.getRecargoCrc()).sum();
        boolean enviado;
        try {
            enviado = avisos.enlaceGenerado(o, numero(o), total);
        } catch (RuntimeException ex) {
            enviado = false;
        }
        if (!enviado) return;
        for (ObligacionFacturaPedido x : lista) {
            if (x.getEnlaceAvisadoEn() == null) {
                x.setEnlaceAvisadoEn(ahora);
                x.setActualizadoEn(ahora);
                datos.guardar(x);
            }
        }
    }

    /** Enlaces ya creados cuyo aviso todavía no salió (canal caído o apagado): se reintenta cada ciclo. */
    void avisarEnlacesPendientes(LocalDateTime ahora) {
        java.util.Map<Long, List<ObligacionFacturaPedido>> porEnlace = new java.util.LinkedHashMap<>();
        for (ObligacionFacturaPedido o : repo.findByEstadoOrderBySolicitadaEnAsc(ObligacionFacturaPedido.VENCIDA, PageRequest.of(0, LOTE))) {
            if (o.getEnlacePagoId() != null && o.getEnlaceAvisadoEn() == null) porEnlace.computeIfAbsent(o.getEnlacePagoId(), k -> new java.util.ArrayList<>()).add(o);
        }
        for (List<ObligacionFacturaPedido> lista : porEnlace.values()) {
            try { avisarEnlace(lista, ahora); } catch (RuntimeException ex) { fallo("aviso del enlace", lista.get(0), ex); }
        }
    }

    private void registrarIntento(List<ObligacionFacturaPedido> lista, LocalDateTime ahora, String error, boolean alertar) {
        for (ObligacionFacturaPedido o : lista) {
            o.setEnlaceIntentos(o.getEnlaceIntentos() + 1);
            o.setEnlaceUltimoIntentoEn(ahora);
            o.setEnlaceUltimoError(error.length() > 80 ? error.substring(0, 80) : error);
            o.setActualizadoEn(ahora);
            if (alertar && (o.getAlertaAdminEn() == null || !ahora.isBefore(o.getAlertaAdminEn().plusHours(HORAS_ENTRE_ALERTAS)))) {
                o.setAlertaAdminEn(ahora);
                avisos.alertaAdmin("no se pudo generar el enlace de pago (obligación " + o.getId() + ", empresa " + o.getEmpresaId()
                    + ", error " + error + "). Se reintenta en el próximo ciclo; nadie queda suspendido mientras no exista el enlace.");
            }
            datos.guardar(o);
        }
    }

    /** Suspende a los 5 días del aviso del enlace si sigue sin pagarse (se relee el estado de ONVO antes de decidir). */
    int suspender(LocalDateTime ahora) {
        int n = 0;
        for (ObligacionFacturaPedido o : repo.findByEstadoOrderBySolicitadaEnAsc(ObligacionFacturaPedido.VENCIDA, PageRequest.of(0, LOTE))) {
            try {
                if (o.getEnlacePagoId() == null || !ObligacionFacturaCalculo.toca(o.getEnlaceAvisadoEn(), ObligacionFacturaCalculo.DIAS_HASTA_SUSPENDER, ahora)) continue;
                EnlacePagoOnvo e = enlaceRepo.findById(o.getEnlacePagoId()).orElse(null);
                if (e == null || !e.abierto()) continue; // sin enlace vigente no se suspende: se regenera primero
                if (e.getCreadoEn() != null && e.getCreadoEn().isAfter(ahora.minusDays(1))) continue; // enlace recién regenerado: un día para pagarlo
                if (enlaces != null) {
                    try { enlaces.conciliarUno(e.getId()); } catch (RuntimeException ex) {
                        continue; // ONVO no respondió: no se puede descartar un pago, así que no se suspende en este ciclo
                    }
                    e = enlaceRepo.findById(e.getId()).orElse(e);
                    if (EnlacePagoOnvo.PAGADO.equals(e.getEstado())) { servicio.onEnlacePagado(e.getId()); continue; }
                    if (!e.abierto()) continue;
                }
                o.setEstado(ObligacionFacturaPedido.SUSPENDIDA);
                o.setSuspendidaEn(ahora);
                o.setActualizadoEn(ahora);
                datos.guardar(o);
                suspension.suspender(o.getEmpresaId(), ahora);
                auditoria.registrar("FACTURA_PEDIDO_SUSPENDIDA", "OBLIGACION_FACTURA", o.getId(), o.getEmpresaId(), "5 dias sin pagar");
                avisos.suspendido(o, numero(o));
                n++;
            } catch (RuntimeException ex) {
                fallo("suspensión", o, ex);
            }
        }
        return n;
    }

    /** A los 10 días de suspensión queda la marca para que el administrador contacte al negocio. No se escribe al negocio. */
    int marcarAContactar(LocalDateTime ahora) {
        int n = 0;
        for (ObligacionFacturaPedido o : repo.findByEstadoOrderBySolicitadaEnAsc(ObligacionFacturaPedido.SUSPENDIDA, PageRequest.of(0, LOTE))) {
            if (o.getAContactarEn() != null || !ObligacionFacturaCalculo.toca(o.getSuspendidaEn(), ObligacionFacturaCalculo.DIAS_HASTA_CONTACTAR, ahora)) continue;
            o.setAContactarEn(ahora);
            o.setActualizadoEn(ahora);
            datos.guardar(o);
            avisos.alertaAdmin("el negocio " + o.getEmpresaId() + " lleva 10 días suspendido por la factura del pedido "
                + o.getPedidoId() + " (recargo ₡" + o.getRecargoCrc() + "): contactalo desde Negocios suspendidos por factura.");
            n++;
        }
        return n;
    }

    private String numero(ObligacionFacturaPedido o) {
        return pedidos.findById(o.getPedidoId()).map(Pedido::getNumeroPedido).orElse(String.valueOf(o.getPedidoId()));
    }

    static final Set<String> ESTADOS_ABIERTOS = Set.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.VENCIDA, ObligacionFacturaPedido.SUSPENDIDA);
}
