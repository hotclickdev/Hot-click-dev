package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Plan;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.envio.ContraEntregaPolitica;
import com.hotclick.service.wallet.AggregatorCommissionMath;
import com.hotclick.service.wallet.AggregatorCommissionMath.Resultado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

/**
 * Motor del Modelo Agregador.
 *
 * Calcula comisiones según el plan de la empresa y acredita el saldo neto
 * al wallet del emprendedor. {@link #acreditarVentaEnTransaccion} va en la transacción
 * de quien la llama (la confirmación del pago o, en los pedidos que esperan la entrega,
 * ese paso posterior; ver PaymentNotificationsFacade): si falla, se revierte junto con ella.
 *
 * <p>Un pedido tiene a lo sumo un crédito de venta: se revisa el ledger antes de
 * acreditar y el índice único uq_wallet_tx_credito_por_pedido lo respalda.
 *
 * <p>{@link #acreditarVentaAsync} es la variante fuera de la transacción: trata el
 * duplicado del índice como benigno y deja en hot_click_wallet_dlq_tb
 * (WalletDlqTxOps, REQUIRES_NEW), que reintenta WalletReconciliacionScheduler, los
 * demás fallos al escribir el crédito. Un fallo anterior (las revisiones previas o
 * el cálculo de la liquidación) no queda en esa tabla.
 */
@Service
public class AggregatorService {

    private static final Logger log = LoggerFactory.getLogger(AggregatorService.class);

    private static final String ORIGEN_POS = "POS";
    private static final String METODO_EFECTIVO = "EFECTIVO";
    private static final String METODO_CONTRA_ENTREGA = "CONTRA_ENTREGA";
    private static final String METODO_CONTRAENTREGA = "CONTRAENTREGA";
    /** Mismos nombres que ya usan la quincena y el reporte de liquidación contra entrega. */
    private static final Set<String> METODOS_COBRO_EN_EFECTIVO =
        Set.of(METODO_EFECTIVO, METODO_CONTRA_ENTREGA, METODO_CONTRAENTREGA);

    /** Reserva contable estimada de la pasarela (ONVO). Solo de config (application.properties), sin default en código. La paga HotClick: no se descuenta al vendedor. */
    @Value("${hotclick.comision.gateway.pct}")
    private int pctGateway;

    /** Fallback si la empresa no tiene plan (Emprendedor). */
    @Value("${hotclick.comision.fallback.pct:9}")
    private BigDecimal pctFallback;

    private final WalletService walletService;
    private final WalletDlqTxOps dlqTxOps;
    private final EmpresaRepository empresaRepo;
    /** Única fuente del % de comisión (plan + extra a no inscritos según el interruptor de factura). */
    private final com.hotclick.service.fiscal.ComisionEfectivaService comisionEfectiva;

    /** Opcional: pedidos cobrados con marketplaceAppFee de ONVO (ONVO ya retuvo la comisión de HotClick). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.repository.PedidoRetencionOnvoRepository retencionRepo;

    /** Para releer la retención bajo bloqueo (B1). Null en pruebas unitarias sin Spring. */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    void setRetencionRepoParaTest(com.hotclick.repository.PedidoRetencionOnvoRepository r) { this.retencionRepo = r; }

    public AggregatorService(WalletService walletService,
                             WalletDlqTxOps dlqTxOps,
                             EmpresaRepository empresaRepo,
                             com.hotclick.service.fiscal.ComisionEfectivaService comisionEfectiva) {
        this.walletService = walletService;
        this.dlqTxOps = dlqTxOps;
        this.empresaRepo = empresaRepo;
        this.comisionEfectiva = comisionEfectiva;
    }

    /**
     * QA-B02-5: acredita la venta dentro de la transacción que confirma el pago (pedido PAGADO + Pago
     * CAPTURADO + billetera). Si la acreditación falla, la excepción sale y se revierte todo junto:
     * no queda un pedido PAGADO con el Pago PENDIENTE ni una venta sin acreditar. Es idempotente: si el
     * pedido ya tiene movimiento en el ledger, no vuelve a acreditar.
     *
     * @return neto acreditado en esta llamada (₡); 0 si no acreditó nada (ya acreditado, efectivo, prueba, retenido
     *         por ONVO o neto ≤ 0). El correo de «dinero liberado» lo usa para no inventar montos.
     */
    @Transactional
    public long acreditarVentaEnTransaccion(Pedido pedido) {
        Long empresaId = pedido.getEmpresaId();
        long bruto = pedido.getTotalPedido() != null ? pedido.getTotalPedido() : 0L;
        if (!acreditable(pedido, empresaId, bruto)) return 0L;
        if (walletService.ventaYaAcreditada(pedido.getId())) {
            log.info("[aggregator] Pedido {} ya acreditado — se ignora", pedido.getId());
            return 0L;
        }
        long costoEnvio = pedido.getCostoEnvio() != null ? pedido.getCostoEnvio() : 0L;
        Liquidacion liquidacion = liquidar(empresaId, bruto, costoEnvio);
        Resultado calc = liquidacion.detalle().resultado();
        if (liquidacion.neto() <= 0) {
            log.warn("[aggregator] Neto ≤ 0 pedido={} — revisar tasas de comisión", pedido.getId());
            return 0L;
        }
        walletService.acreditarVenta(
            empresaId, liquidacion.neto(), bruto, calc.comisionSaas(), calc.comisionGw(), pedido.getId());
        log.info("[aggregator] Venta acreditada pedido={} empresa={} bruto=₡{} envio=₡{} comSaas=₡{} comGw=₡{} neto=₡{}",
            pedido.getId(), empresaId, bruto, liquidacion.envio(), calc.comisionSaas(), calc.comisionGw(), liquidacion.neto());
        return liquidacion.neto();
    }

    /** Guardas previas de {@link #acreditarVentaEnTransaccion}: false (y lo deja en el log) si la venta no entra al wallet. */
    private boolean acreditable(Pedido pedido, Long empresaId, long bruto) {
        if (empresaId == null) {
            log.warn("[aggregator] Pedido {} sin empresa — no se acredita wallet", pedido.getId());
            return false;
        }
        if (sinAcreditacionPorEfectivo(pedido)) {
            log.info("[aggregator] Pedido {} cobrado en efectivo/contra entrega: el negocio ya tiene el dinero, no entra al wallet", pedido.getId());
            return false;
        }
        if (pedido.isEsPrueba()) {
            // P-04: cobrado con llave ONVO de prueba; no es plata real y no entra al wallet.
            log.warn("[aggregator] Pedido {} es_prueba: no se acredita wallet", pedido.getId());
            return false;
        }
        if (bruto <= 0) {
            log.warn("[aggregator] Pedido {} total ≤ 0 — no se acredita wallet", pedido.getId());
            return false;
        }
        if (retenidoPorOnvo(pedido)) {
            log.info("[aggregator] Pedido {} cobrado con comisión retenida por ONVO: no se acredita wallet (ONVO paga al negocio)", pedido.getId());
            return false;
        }
        return true;
    }

    /**
     * Ajuste por envío (decisión del dueño 2026-12-25: la comisión es siempre sobre los productos): si ONVO retuvo su
     * comisión sobre el total cobrado, lo retenido de más por el envío le corresponde al negocio, sea cual sea el método
     * de envío. Al entregar se le acredita {@code retenidoOnvo - comisión sobre productos} (ver
     * {@link AggregatorCommissionMath#retencionSobreProductos}) y la plataforma asume el costo. Solo tarjeta con
     * retención ONVO confirmada: efectivo, cobro de prueba, retención por revisar y la rama normal no generan nada.
     * Idempotente.
     *
     * @return monto acreditado en esta llamada (0 si no corresponde o ya estaba).
     */
    @Transactional
    public long acreditarAjusteEnvioPropio(Pedido pedido) {
        if (pedido == null) return 0L;
        Long empresaId = pedido.getEmpresaId();
        if (empresaId == null || pedido.isEsPrueba() || esCobroEnEfectivo(pedido)) return 0L;
        long envio = pedido.getCostoEnvio() != null ? pedido.getCostoEnvio() : 0L;
        if (envio <= 0) return 0L;
        // B1: bloquea la fila de retención hasta el commit; un reembolso total concurrente espera y ve este ajuste (o lo
        // cierra antes y aquí se ve REEMBOLSADA). Sin esto el ajuste podía quedar sin reversa.
        RetencionOnvoBloqueo.tomar(retencionRepo, entityManager, pedido.getId());
        if (retencionPorRevisar(pedido.getId()) || retencionReembolsada(pedido.getId())) return 0L;
        BigDecimal pct = retencionOnvoPct(pedido.getId()).orElse(null);
        long bruto = pedido.getTotalPedido() != null ? pedido.getTotalPedido() : 0L;
        long monto = AggregatorCommissionMath.retencionSobreProductos(bruto, envio, pct).ajusteEnvio();
        if (monto <= 0) return 0L;
        boolean acreditado = walletService.acreditarAjusteEnvioPropio(empresaId, monto, pedido.getId());
        if (acreditado) {
            log.info("[aggregator] Ajuste envío propio pedido={} empresa={} envio=₡{} fee={}% ajuste=₡{} (lo asume la plataforma)",
                pedido.getId(), empresaId, envio, pct, monto);
        }
        return acreditado ? monto : 0L;
    }

    /**
     * Variante asíncrona con DLQ. Desde QA-B02-5 la confirmación de pagos usa
     * {@link #acreditarVentaEnTransaccion} (atómica); esta queda para reprocesos fuera de la confirmación
     * y hoy ninguna clase del código principal la llama.
     *
     * Ejecuta en el pool taskExecutor (hilo separado, sin TX del llamador).
     */
    @Async("taskExecutor")
    public void acreditarVentaAsync(Pedido pedido) {
        Long empresaId = pedido.getEmpresaId();
        long bruto = pedido.getTotalPedido() != null ? pedido.getTotalPedido() : 0L;

        if (empresaId == null) {
            log.warn("[aggregator] Pedido {} sin empresa — no se acredita wallet", pedido.getId());
            return;
        }
        if (sinAcreditacionPorEfectivo(pedido)) {
            log.info("[aggregator] Pedido {} cobrado en efectivo/contra entrega: el negocio ya tiene el dinero, no entra al wallet", pedido.getId());
            return;
        }
        if (pedido.isEsPrueba()) {
            // P-04: cobrado con llave ONVO de prueba; no es plata real y no entra al wallet.
            log.warn("[aggregator] Pedido {} es_prueba: no se acredita wallet", pedido.getId());
            return;
        }
        if (bruto <= 0) {
            log.warn("[aggregator] Pedido {} total ≤ 0 — no se acredita wallet", pedido.getId());
            return;
        }

        if (retenidoPorOnvo(pedido)) {
            log.info("[aggregator] Pedido {} cobrado con comisión retenida por ONVO: no se acredita wallet (ONVO paga al negocio)", pedido.getId());
            return;
        }
        long costoEnvio = pedido.getCostoEnvio() != null ? pedido.getCostoEnvio() : 0L;
        Liquidacion liquidacion = liquidar(empresaId, bruto, costoEnvio);
        Resultado calc = liquidacion.detalle().resultado();
        long neto = liquidacion.neto();
        if (neto <= 0) {
            log.warn("[aggregator] Neto ≤ 0 pedido={} — revisar tasas de comisión", pedido.getId());
            return;
        }

        try {
            walletService.acreditarVenta(
                empresaId, neto, bruto, calc.comisionSaas(), calc.comisionGw(), pedido.getId());
            log.info("[aggregator] Venta acreditada pedido={} empresa={} bruto=₡{} envio=₡{} comSaas=₡{} comGw=₡{} neto=₡{}",
                pedido.getId(), empresaId, bruto, liquidacion.envio(), calc.comisionSaas(), calc.comisionGw(), neto);

        } catch (DataIntegrityViolationException dup) {
            log.info("[aggregator] Acreditación duplicada ignorada (constraint) — pedido={} empresa={}",
                pedido.getId(), empresaId);

        } catch (Exception e) {
            log.error("[aggregator] FALLO al acreditar pedido={} empresa={} neto=₡{} — encolando en DLQ: {}",
                pedido.getId(), empresaId, calc.neto(), e.getMessage());
            try {
                dlqTxOps.encolar(empresaId, pedido.getId(), bruto,
                    calc.comisionSaas(), calc.comisionGw(), neto, e.getMessage());
            } catch (Exception dlqEx) {
                log.error("[aggregator] CRÍTICO — No se pudo encolar en DLQ: pedido={} empresa={} neto=₡{}. "
                        + "REQUIERE RECONCILIACIÓN MANUAL. DLQ error: {}",
                    pedido.getId(), empresaId, neto, dlqEx.getMessage());
            }
        }
    }

    /** Comisión con los datos del plan que la explican (mínimo = 0 si el plan no lo aplica). */
    public record DetalleComision(String plan, BigDecimal porcentaje, long minimo, Resultado resultado) {}

    /** Lo que recibe el negocio por un pedido: {@code neto = productos - comisión + envío}. */
    public record Liquidacion(long envio, DetalleComision detalle, long neto, boolean retenidoOnvo, long ajusteEnvio) {
        public Liquidacion(long envio, DetalleComision detalle, long neto) { this(envio, detalle, neto, false, 0L); }
        public Liquidacion(long envio, DetalleComision detalle, long neto, boolean retenidoOnvo) {
            this(envio, detalle, neto, retenidoOnvo, 0L);
        }
    }

    /** % que ONVO retuvo para HotClick en este pedido, si se cobró a una cuenta conectada con su % sincronizado. */
    public java.util.Optional<BigDecimal> retencionOnvoPct(Long pedidoId) {
        if (retencionRepo == null || pedidoId == null) return java.util.Optional.empty();
        try {
            return retencionRepo.findByPedidoId(pedidoId).map(com.hotclick.model.PedidoRetencionOnvo::getFeePct);
        } catch (RuntimeException e) {
            // Fail-closed: si no se puede saber, no se acredita ni se calcula como retenido a ciegas.
            log.error("[aggregator] No se pudo leer la retención ONVO del pedido {}: {}", pedidoId, e.getClass().getSimpleName());
            throw e;
        }
    }

    /** La retención de este pedido quedó POR_REVISAR (ONVO no confirmó la cuenta): la resuelve un ADMIN a mano. */
    public boolean retencionPorRevisar(Long pedidoId) {
        if (retencionRepo == null || pedidoId == null) return false;
        return retencionRepo.findByPedidoId(pedidoId).map(com.hotclick.model.PedidoRetencionOnvo::porRevisar).orElse(false);
    }

    /** Pedido reembolsado por completo: la retención quedó cerrada y no hay comisión ni ajuste que acreditar. */
    public boolean retencionReembolsada(Long pedidoId) {
        if (retencionRepo == null || pedidoId == null) return false;
        return retencionRepo.findByPedidoId(pedidoId).map(com.hotclick.model.PedidoRetencionOnvo::reembolsada).orElse(false);
    }

    boolean retenidoPorOnvo(Pedido pedido) {
        return retencionOnvoPct(pedido.getId()).isPresent();
    }

    /**
     * Liquidación de un pedido concreto. Si ONVO ya retuvo la comisión (marketplaceAppFee), no se descuenta otra
     * vez. La comisión es la misma regla que en la billetera: {@code pct} sobre los productos (sin envío). ONVO retiene
     * sobre el total cobrado; la diferencia ({@code ajusteEnvio}) se le acredita al negocio en la billetera al entregar,
     * así que {@code neto = total - comisión} = lo que paga ONVO + el ajuste. Sin cuenta conectada, el cálculo es el
     * de siempre.
     */
    public Liquidacion liquidarPedido(Pedido pedido) {
        long bruto = pedido.getTotalPedido() != null ? pedido.getTotalPedido() : 0L;
        long costoEnvio = pedido.getCostoEnvio() != null ? pedido.getCostoEnvio() : 0L;
        java.util.Optional<BigDecimal> retenido = retencionOnvoPct(pedido.getId());
        if (retenido.isEmpty()) return liquidar(pedido.getEmpresaId(), bruto, costoEnvio);
        long envio = Math.max(0L, Math.min(costoEnvio, bruto));
        BigDecimal pct = retenido.get();
        var ret = AggregatorCommissionMath.retencionSobreProductos(bruto, envio, pct);
        Resultado r = new Resultado(ret.comision(), 0, bruto - ret.comision(), ret.comision());
        Empresa empresa = pedido.getEmpresaId() == null ? null : empresaRepo.findByIdWithPlan(pedido.getEmpresaId()).orElse(null);
        DetalleComision detalle = new DetalleComision(nombrePlan(empresa, empresa != null ? empresa.getPlan() : null), pct, 0, r);
        return new Liquidacion(envio, detalle, r.neto(), true, ret.ajusteEnvio());
    }

    /** La comisión se cobra sobre los productos; el envío se le paga completo al negocio. */
    public Liquidacion liquidar(Long empresaId, long bruto, long costoEnvio) {
        long envio = Math.max(0L, Math.min(costoEnvio, bruto));
        DetalleComision detalle = detalleParaEmpresa(empresaId, AggregatorCommissionMath.baseProductos(bruto, envio));
        return new Liquidacion(envio, detalle, detalle.resultado().neto() + envio);
    }

    /**
     * Mismo cálculo que acredita el wallet; solo lectura, para mostrarle al vendedor lo que va a recibir.
     * El % sale de {@link com.hotclick.service.fiscal.ComisionEfectivaService} (misma fuente que la retención ONVO y
     * la ficha del admin): plan + extra a no inscritos según el interruptor de factura. Base: los {@code bruto}
     * que recibe (productos, sin envío), la misma en la retención ONVO (ver {@link #liquidarPedido}).
     * Fail-closed: si la fuente falla, la excepción sale y no se acredita.
     */
    public DetalleComision detalleParaEmpresa(Long empresaId, long bruto) {
        Empresa empresa = empresaRepo.findByIdWithPlan(empresaId).orElse(null);
        Plan plan = empresa != null ? empresa.getPlan() : null;
        String nombrePlan = nombrePlan(empresa, plan);
        BigDecimal planPct = plan != null && plan.getComisionPorcentaje() != null
            ? plan.getComisionPorcentaje()
            : pctFallback;
        var d = empresa != null
            ? comisionEfectiva.desglose(planPct, empresa.getSituacionFiscal(), empresa.isFiscalVerificado())
            : comisionEfectiva.desglose(planPct, null);
        BigDecimal pct = d.efectivaPct();
        // V185: sin mínimo por venta. comision_minima_crc queda en la BD solo como historia.
        Resultado resultado = AggregatorCommissionMath.calcular(
            bruto, pct, false, 0, pctGateway);
        return new DetalleComision(nombrePlan, pct, 0, resultado);
    }

    private static String nombrePlan(Empresa empresa, Plan plan) {
        if (plan != null && plan.getNombre() != null) {
            return plan.getNombre();
        }
        if (empresa != null && empresa.getPlanSaas() != null) {
            return empresa.getPlanSaas();
        }
        return AggregatorCommissionMath.PLAN_EMPRENDEDOR;
    }

    /** Decisión HOT_CLICK 12-oct-2026: el efectivo cobrado en el POS no se acredita ni se liquida. */
    public static boolean esEfectivoPos(Pedido pedido) {
        return pedido != null && ORIGEN_POS.equalsIgnoreCase(pedido.getOrigen())
            && pedido.getMetodoPago() != null && METODO_EFECTIVO.equalsIgnoreCase(pedido.getMetodoPago().trim());
    }

    /**
     * Decisión del dueño 21-oct-2026: el efectivo y la contra entrega no acreditan billetera: el negocio
     * ya tiene el dinero o lo cobra el mensajero. El método se normaliza igual que en
     * PedidoPagoManualService (mayúsculas; guion y espacio a "_").
     */
    public static boolean esCobroEnEfectivo(Pedido pedido) {
        if (pedido == null || pedido.getMetodoPago() == null) {
            return false;
        }
        return METODOS_COBRO_EN_EFECTIVO.contains(normalizarMetodo(pedido.getMetodoPago()));
    }

    /**
     * Contra entrega de Envío Normal fuera del POS: la cobra el mensajero de HotClick
     * (ContraEntregaPolitica.montoAlEntregar), así que SÍ acredita la billetera del negocio.
     */
    public static boolean esContraEntregaEnvioNormal(Pedido pedido) {
        return esCobroEnEfectivo(pedido)
            && !ORIGEN_POS.equalsIgnoreCase(pedido.getOrigen())
            && ContraEntregaPolitica.esEnvioNormal(pedido.getMetodoEnvio());
    }

    /** Efectivo/contra entrega que no entra a la billetera (todo salvo la contra entrega de Envío Normal). */
    public static boolean sinAcreditacionPorEfectivo(Pedido pedido) {
        return esCobroEnEfectivo(pedido) && !esContraEntregaEnvioNormal(pedido);
    }

    private static String normalizarMetodo(String metodo) {
        return metodo.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    }
}
