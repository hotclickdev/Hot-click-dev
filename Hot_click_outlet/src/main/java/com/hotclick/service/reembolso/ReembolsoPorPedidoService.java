package com.hotclick.service.reembolso;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoReembolso;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoReembolsoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.OnvoService.OnvoReembolso;
import com.hotclick.service.payment.CompraPaquetes;
import com.hotclick.service.payment.OnvoCobroVerificador;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.service.pedido.PedidoEstadoMaquina;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ReembolsoException;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ResolucionManual;
import com.hotclick.service.reembolso.ReembolsoOnvoService.Resultado;
import com.hotclick.service.reembolso.ReembolsoOnvoService.WebhookResultado;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Reembolso POR PEDIDO (paquete) de una compra con varios negocios: un solo cobro de ONVO y varios pedidos
 * ({@code grupo_pago}). Decisión del dueño (2026-12-20, hallazgo F3b-002): cada negocio se devuelve por separado con
 * el reembolso PARCIAL de ONVO ({@code amount}) por el total de ESE pedido (productos, envío e IVA como se cobró);
 * se cancela solo ese pedido, se repone solo su stock y se revierte solo su crédito. El resto del grupo no cambia.
 * <p>Reglas (fail-closed: ante la duda 409 con mensaje claro y no se devuelve nada):
 * <ul>
 *   <li>La suma de los pedidos del grupo tiene que ser lo cobrado en ONVO.</li>
 *   <li>Lo ya devuelto + lo que está en curso + este monto no puede superar lo cobrado (con el grupo bloqueado
 *       {@code FOR UPDATE}: doble clic o peticiones simultáneas no reservan dos veces el mismo pedido).</li>
 *   <li>El pago pasa a REEMBOLSADO solo cuando se devolvió el total cobrado; mientras tanto sigue CAPTURADO y los demás
 *       pedidos siguen su curso.</li>
 *   <li>SINPE por ONVO: la API no lo devuelve; el pedido queda en REEMBOLSO_PENDIENTE (202) y el admin lo registra con
 *       {@code resolverManual(DEVUELTO)}, que aplica SOLO a ese pedido.</li>
 * </ul>
 * El estado de cada reembolso vive en {@link PedidoReembolso} (una fila por pedido). Los correos de reembolso siguen
 * apagados por defecto (interruptores de {@code ReembolsoCorreoEnvio}).
 */
@Service
public class ReembolsoPorPedidoService {

    private static final Logger log = LoggerFactory.getLogger(ReembolsoPorPedidoService.class);

    public static final String MSG_OK_PAQUETE =
        "Reembolso confirmado por ONVO. Este pedido quedó cancelado; los demás pedidos de la compra siguen como estaban.";
    public static final String MSG_SINPE_PAQUETE =
        "Este pedido se pagó por SINPE Móvil con ONVO y la API de ONVO no devuelve pagos SINPE. Quedó en "
            + "REEMBOLSO_PENDIENTE solo este pedido: el reembolso lo hace ONVO a mano. Escribile a ONVO por correo con el "
            + "número de pedido y el monto de ESTE pedido (%s, no el total de la compra); cuando ONVO confirme la "
            + "devolución, registrala como devuelta en este pedido. Los demás pedidos de la compra no cambian.";
    public static final String MSG_GRUPO_NO_CUADRA =
        "El total de los pedidos de la compra no coincide con lo cobrado en ONVO. No se devolvió nada; revisalo antes "
            + "de reembolsar.";
    public static final String MSG_EXCEDE =
        "Devolver este pedido haría que lo reembolsado supere lo cobrado en ONVO. No se devolvió nada.";
    public static final String MSG_LEGACY =
        "La compra tiene pendiente un reembolso del cobro completo (de todos sus pedidos), así que no se puede aplicar "
            + "a un solo pedido. No se devolvió nada; revisalo con soporte técnico.";
    public static final String MSG_DEVOLUCION_FUERA =
        "La compra tiene devoluciones registradas fuera del reembolso por pedido (por ejemplo, una sobreventa resuelta), "
            + "así que no se puede saber qué pedido ya se devolvió. No se devolvió nada; revisalo con soporte técnico.";
    public static final String MSG_SIN_MONTO = "El pedido no tiene un monto para devolver. No se devolvió nada.";
    public static final String MSG_ONVO_DISTINTO =
        "ONVO informa un reembolso de este cobro que no está registrado acá, o el monto no coincide. No se pidió otro. "
            + "Revisalo en el panel de ONVO antes de volver a intentarlo.";
    public static final String MSG_RECHAZO_PAQUETE =
        "ONVO rechazó el reembolso (%s). No se devolvió nada y el pedido volvió a su estado anterior.";

    private static final long CENTIMOS_POR_COLON = 100L;
    private static final String INTENT_CAPTURADO = "succeeded";
    private static final String INTENT_PARCIAL = "partially_refunded";
    private static final String REFUND_EXITOSO = "succeeded";
    private static final String RESOLUCION_NO_DEVUELTO_SIN_ID = "NO_DEVUELTO_SIN_ID";
    private static final String OPERADOR_POR_DEFECTO = "ADMIN";

    private final PedidoRepository pedidoRepository;
    private final PagoRepository pagoRepository;
    private final OnvoService onvoService;
    private final ReembolsoStockService stockService;
    private final PedidoReembolsoRepository reembolsoRepository;
    private final PedidoGrupoService grupoService;
    private final TransactionTemplate tx;
    private final ReembolsoPorPedidoAcceso acceso;

    @Autowired(required = false)
    private com.hotclick.service.wallet.WalletCreditService walletCredit;
    /** V299: devolver el paquete anula su obligación de factura, igual que el reembolso del cobro completo. */
    @Autowired(required = false)
    private com.hotclick.service.fiscal.obligacion.ObligacionFacturaService obligacionFactura;
    @Autowired(required = false)
    private com.hotclick.service.email.ReembolsoCorreoAviso correoAviso;
    @Autowired(required = false)
    private com.hotclick.repository.PedidoRetencionOnvoRepository retencionRepo;

    /** Para releer la retención bajo bloqueo (B1). Null en pruebas unitarias sin Spring. */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Autowired
    public ReembolsoPorPedidoService(PedidoRepository pedidoRepository, PagoRepository pagoRepository,
                                     OnvoService onvoService, ReembolsoStockService stockService,
                                     PedidoReembolsoRepository reembolsoRepository, PedidoGrupoService grupoService,
                                     PlatformTransactionManager txManager) {
        this.pedidoRepository = pedidoRepository;
        this.pagoRepository = pagoRepository;
        this.onvoService = onvoService;
        this.stockService = stockService;
        this.reembolsoRepository = reembolsoRepository;
        this.grupoService = grupoService;
        this.tx = new TransactionTemplate(txManager);
        this.acceso = new ReembolsoPorPedidoAcceso(pedidoRepository, pagoRepository, reembolsoRepository);
    }

    /** Pedido, su grupo (bloqueado), y el pago único del cobro. */
    private record Ctx(Pedido pedido, List<Pedido> grupo, Pago pago) {}

    private record Lectura(String token, boolean reconsulta, boolean sinpeOnvo) {}

    private record Preparado(Long pedidoId, Long pagoId, String intentId, String refundIdExistente, String numeroPedido,
                             int monto, String moneda, int totalPago, int yaDevuelto, int otrosActivos, String key) {}

    /** true si el pedido es de una compra con más de un pedido bajo el mismo cobro (grupo_pago). */
    public boolean aplica(Long pedidoId) {
        if (pedidoId == null) return false;
        return Boolean.TRUE.equals(tx.execute(s -> {
            Pedido p = pedidoRepository.findById(pedidoId).orElse(null);
            return p != null && grupoDe(p).size() > 1;
        }));
    }

    private List<Pedido> grupoDe(Pedido p) {
        String g = p.getGrupoPago();
        if (g == null || g.isBlank()) return List.of(p);
        List<Pedido> lista = pedidoRepository.findByGrupoPagoOrderByIdAsc(g);
        return lista == null || lista.isEmpty() ? List.of(p) : lista;
    }

    private Pago pagoDelGrupo(List<Pedido> grupo) {
        for (Pedido p : grupo) {
            if (p.getId() == null) continue;
            Optional<Pago> pago = pagoRepository.findTopByPedidoId(p.getId());
            if (pago.isPresent()) return pago.get();
        }
        return CompraPaquetes.pagoDe(grupo.get(0), pagoRepository).orElse(null);
    }

    /**
     * Bloquea el pago del cobro y después el grupo completo (FOR UPDATE, orden por id), relee y devuelve el pedido, el
     * grupo y el pago. Mismo orden que captura, expiración y sobreventa (Pago → Pedidos → Productos) para no cruzarse
     * en deadlock con ellos.
     */
    private Ctx bloquear(Long pedidoId) {
        Pedido base = pedidoRepository.findById(pedidoId)
            .orElseThrow(() -> new ReembolsoException(404, ReembolsoOnvoService.MSG_NO_EXISTE));
        Pago pago = bloquearPago(grupoDe(base));
        List<Pedido> grupo = grupoService.bloquearGrupo(base);
        Pedido pedido = grupo.stream().filter(p -> Objects.equals(p.getId(), pedidoId)).findFirst()
            .orElseThrow(() -> new ReembolsoException(409, ReembolsoOnvoService.MSG_CAMBIO));
        return new Ctx(pedido, grupo, pago);
    }

    /** El pago del grupo, leído y bloqueado en la misma consulta (FOR UPDATE). */
    private Pago bloquearPago(List<Pedido> grupo) {
        for (Pedido p : grupo) {
            if (p.getId() == null) continue;
            Optional<Pago> pago = pagoRepository.findTopByPedidoIdForUpdate(p.getId());
            if (pago.isPresent()) return pago.get();
        }
        return CompraPaquetes.pagoDe(grupo.get(0), pagoRepository)
            .flatMap(p -> pagoRepository.findByIdForUpdate(p.getId())).orElse(null);
    }

    // ---------------------------------------------------------------- reembolso nuevo (tarjeta) o SINPE manual

    public Resultado reembolsar(Long pedidoId, String operador) {
        Lectura l = tx.execute(s -> leer(pedidoId));
        if (l.sinpeOnvo()) return tx.execute(s -> pasarSinpeAManual(pedidoId, operador));
        String intentId = l.reconsulta() ? null : intentDe(l.token());
        Preparado p = tx.execute(s -> preparar(pedidoId, l.token(), intentId, operador));
        if (p.refundIdExistente() != null) return reconsultar(pedidoId, p, operador);
        return pedirNuevo(pedidoId, p, operador);
    }

    private Lectura leer(Long pedidoId) {
        Pedido pedido = pedidoRepository.findById(pedidoId)
            .orElseThrow(() -> new ReembolsoException(404, ReembolsoOnvoService.MSG_NO_EXISTE));
        Pago pago = pagoDelGrupo(grupoDe(pedido));
        PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
        boolean reconsulta = fila != null && PedidoReembolso.PENDIENTE.equals(fila.getEstado()) && fila.getOnvoReembolsoId() != null;
        return new Lectura(pago == null ? null : pago.getMerchantToken(), reconsulta, ReembolsoOnvoService.esSinpeOnvo(pago));
    }

    /**
     * Valida con el grupo bloqueado y reserva el monto del pedido (fila RESERVADO, pedido en REEMBOLSO_PENDIENTE).
     * Un segundo clic ve la fila y no reserva otra vez; el tope de lo cobrado se comprueba con las demás reservas.
     */
    private PedidoReembolso reservar(Ctx c, PedidoReembolso existente, String operador) {
        Pedido pedido = c.pedido();
        Pago pago = exigirPagoOnvoCapturado(c.pago());
        exigirGrupoCuadra(c.grupo(), pago);
        String estado = PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido());
        boolean cancelado = Constants.PEDIDO_CANCELADO.equals(estado);
        boolean yaPendiente = Constants.PEDIDO_REEMBOLSO_PENDIENTE.equals(estado);
        exigirEstadoReembolsable(estado, yaPendiente, cancelado, existente);
        int monto = nz(pedido.getTotalPedido());
        if (monto <= 0) throw new ReembolsoException(409, MSG_SIN_MONTO);
        if (otrosYDevuelto(pago, pedido.getId()) + monto > pago.getMonto()) {
            throw new ReembolsoException(409, MSG_EXCEDE);
        }
        exigirDevolucionesConocidas(pago, cancelado);
        PedidoReembolso fila = existente != null ? existente : new PedidoReembolso();
        fila.setPedidoId(pedido.getId());
        fila.setPagoId(pago.getId());
        fila.setMonto(monto);
        fila.setEstado(PedidoReembolso.RESERVADO);
        fila.setError(null);
        fila.setSolicitadoPor(quien(operador));
        if (!yaPendiente) {
            fila.setEstadoPedidoPrevio(estado);
            if (!cancelado) pedido.setEstadoPedido(Constants.PEDIDO_REEMBOLSO_PENDIENTE);
        }
        acceso.guardarPedido(pedido);
        return acceso.guardarFila(fila);
    }

    /** El cobro tiene que ser de ONVO (tarjeta o SINPE), seguir CAPTURADO y no tener un reembolso del cobro completo. */
    private static Pago exigirPagoOnvoCapturado(Pago pago) {
        if (pago == null) throw new ReembolsoException(409, ReembolsoOnvoService.MSG_SIN_PAGO_ONVO);
        if (Constants.PAGO_REEMBOLSADO.equals(pago.getEstadoPago())) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_YA_REEMBOLSADO);
        }
        if (Constants.PAGO_REEMBOLSO_PENDIENTE.equals(pago.getEstadoPago())) {
            throw new ReembolsoException(409, MSG_LEGACY);
        }
        boolean onvo = Constants.PROVEEDOR_ONVO.equalsIgnoreCase(pago.getProveedor()) || ReembolsoOnvoService.esSinpeOnvo(pago);
        if (!onvo || !Constants.PAGO_CAPTURADO.equals(pago.getEstadoPago())) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_SIN_PAGO_ONVO);
        }
        return pago;
    }

    private static void exigirGrupoCuadra(List<Pedido> grupo, Pago pago) {
        long sumaGrupo = grupo.stream().mapToLong(p -> nz(p.getTotalPedido())).sum();
        if (pago.getMonto() == null || sumaGrupo != pago.getMonto().longValue()) {
            throw new ReembolsoException(409, MSG_GRUPO_NO_CUADRA);
        }
    }

    private static void exigirEstadoReembolsable(String estado, boolean yaPendiente, boolean cancelado,
                                                 PedidoReembolso existente) {
        if (yaPendiente && existente == null) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_EN_DUDA_PREVIO);
        }
        if (!yaPendiente && !cancelado && !ReembolsoOnvoService.REEMBOLSABLES.contains(estado)) {
            throw new ReembolsoException(409, String.format(ReembolsoOnvoService.MSG_ESTADO, estado));
        }
    }

    private static String quien(String operador) {
        return operador == null || operador.isBlank() ? OPERADOR_POR_DEFECTO : operador;
    }

    /**
     * Revisión A2: una sobreventa parcial devuelve (o deja por devolver) un paquete sin fila de reembolso por pedido.
     * Si este pedido ya está CANCELADO y hay sobreventa pendiente, o si lo devuelto del pago no es exactamente la suma
     * de las filas COMPLETADO, no se sabe qué paquete se devolvió: 409 y no se pide nada a ONVO (evita devolver dos
     * veces el mismo paquete).
     */
    private void exigirDevolucionesConocidas(Pago pago, boolean pedidoCancelado) {
        if (pedidoCancelado && nz(pago.getMontoReembolsoPendiente()) > 0) {
            throw new ReembolsoException(409, MSG_DEVOLUCION_FUERA);
        }
        List<PedidoReembolso> filas = reembolsoRepository.findByPagoId(pago.getId());
        long completado = 0;
        if (filas != null) {
            completado = filas.stream().filter(f -> PedidoReembolso.COMPLETADO.equals(f.getEstado()))
                .mapToLong(f -> nz(f.getMonto())).sum();
        }
        if (nz(pago.getMontoReembolsado()) != completado) {
            throw new ReembolsoException(409, MSG_DEVOLUCION_FUERA);
        }
    }

    /** Ya devuelto (pago) + montos de sobreventa + reservas de los DEMÁS pedidos del cobro. */
    private long otrosYDevuelto(Pago pago, Long pedidoId) {
        return (long) nz(pago.getMontoReembolsado()) + nz(pago.getMontoReembolsoPendiente()) + otrosActivos(pago, pedidoId);
    }

    private int otrosActivos(Pago pago, Long pedidoId) {
        List<PedidoReembolso> filas = reembolsoRepository.findByPagoId(pago.getId());
        if (filas == null) return 0;
        return filas.stream().filter(f -> f.activo() && !Objects.equals(f.getPedidoId(), pedidoId))
            .mapToInt(f -> nz(f.getMonto())).sum();
    }

    private static int nz(Integer v) { return v == null ? 0 : v; }

    private Resultado pasarSinpeAManual(Long pedidoId, String operador) {
        Ctx c = bloquear(pedidoId);
        if (!ReembolsoOnvoService.esSinpeOnvo(c.pago())) throw new ReembolsoException(409, ReembolsoOnvoService.MSG_CAMBIO);
        PedidoReembolso existente = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
        if (existente != null) {
            switch (existente.getEstado()) {
                case PedidoReembolso.MANUAL -> {
                    return resultadoManual(c, existente);
                }
                case PedidoReembolso.COMPLETADO -> throw new ReembolsoException(409, ReembolsoOnvoService.MSG_YA_REEMBOLSADO);
                case PedidoReembolso.EN_VUELO, PedidoReembolso.PENDIENTE ->
                    throw new ReembolsoException(409, ReembolsoOnvoService.MSG_EN_DUDA_PREVIO);
                default -> { /* RESERVADO o RECHAZADO: se reserva de nuevo */ }
            }
        }
        PedidoReembolso fila = reservar(c, existente, operador);
        fila.setEstado(PedidoReembolso.MANUAL);
        acceso.guardarFila(fila);
        if (correoAviso != null) {
            correoAviso.sinpeEnGestion(c.pedido(), c.pago(),
                com.hotclick.service.email.ReembolsoCorreoAviso.motivoDe(fila.getEstadoPedidoPrevio()), fila.getMonto());
        }
        log.info("[reembolso] Pedido {}: SINPE por ONVO, reembolso manual de ₡{} (solo este paquete)", pedidoId, fila.getMonto());
        return resultadoManual(c, fila);
    }

    private static Resultado resultadoManual(Ctx c, PedidoReembolso fila) {
        return new Resultado(202, String.format(MSG_SINPE_PAQUETE, com.hotclick.utils.FormatoColones.colones(fila.getMonto())),
            c.pedido().getEstadoPedido(),
            c.pago().getEstadoPago(), ReembolsoOnvoService.CODIGO_SINPE_MANUAL);
    }

    private Preparado preparar(Long pedidoId, String tokenLeido, String intentId, String operador) {
        Ctx c = bloquear(pedidoId);
        PedidoReembolso existente = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
        if (existente != null) {
            switch (existente.getEstado()) {
                case PedidoReembolso.COMPLETADO -> throw new ReembolsoException(409, ReembolsoOnvoService.MSG_YA_REEMBOLSADO);
                case PedidoReembolso.MANUAL, PedidoReembolso.EN_VUELO ->
                    throw new ReembolsoException(409, ReembolsoOnvoService.mensajeReplay(existente.getError()));
                case PedidoReembolso.PENDIENTE -> {
                    if (existente.getOnvoReembolsoId() == null) {
                        throw new ReembolsoException(409, ReembolsoOnvoService.MSG_EN_DUDA_PREVIO);
                    }
                    return new Preparado(pedidoId, existente.getPagoId(), null, existente.getOnvoReembolsoId(),
                        c.pedido().getNumeroPedido(), 0, null, 0, 0, 0, null);
                }
                default -> { /* RESERVADO o RECHAZADO: se continúa con la misma fila */ }
            }
        }
        Pago pago = c.pago();
        if (pago == null || tokenLeido == null || !tokenLeido.equals(pago.getMerchantToken())) {
            throw new ReembolsoException(409, intentId == null && tokenLeido == null
                ? ReembolsoOnvoService.MSG_SIN_INTENT : ReembolsoOnvoService.MSG_CAMBIO);
        }
        if (intentId == null || !onvoService.reembolsable(intentId)) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_SIN_INTENT);
        }
        PedidoReembolso fila = reservar(c, existente, operador);
        if (fila.getIdempotencyKey() == null || existente == null || PedidoReembolso.RECHAZADO.equals(existente.getEstado())) {
            fila.setIdempotencyKey("hc-reembolso-pedido-" + pedidoId + "-" + System.currentTimeMillis());
            acceso.guardarFila(fila);
        }
        return new Preparado(pedidoId, pago.getId(), intentId, null, c.pedido().getNumeroPedido(), fila.getMonto(),
            pago.getMoneda(), pago.getMonto(), nz(pago.getMontoReembolsado()), otrosActivos(pago, pedidoId), fila.getIdempotencyKey());
    }

    private Resultado reconsultar(Long pedidoId, Preparado p, String operador) {
        OnvoReembolso r;
        try {
            r = onvoService.obtenerReembolso(p.refundIdExistente());
        } catch (RuntimeException e) {
            log.warn("[reembolso] Pedido {}: no se pudo leer el refund {}: {}", pedidoId,
                OnvoService.enmascarar(p.refundIdExistente()), e.getClass().getSimpleName());
            throw new ReembolsoException(502, ReembolsoOnvoService.MSG_EN_DUDA);
        }
        return exigirOk(tx.execute(s -> aplicarRespuesta(pedidoId, r, operador)));
    }

    private Resultado pedirNuevo(Long pedidoId, Preparado p, String operador) {
        Map<?, ?> intent = leerIntent(p.intentId());
        if (intent == null) {
            descartarSiSigue(pedidoId, PedidoReembolso.RESERVADO, p.key(), "No se pudo leer el cobro en ONVO.");
            throw new ReembolsoException(502, ReembolsoOnvoService.MSG_EN_DUDA);
        }
        // Relectura DESPUÉS de consultar ONVO: entre preparar y aquí otro reembolso del grupo pudo completarse y la
        // instantánea ya se quedó corta (el receivedAmount de ONVO bajó sin que la instantánea lo sepa).
        long devueltoAhora = devueltoActual(p.pagoId(), p.pedidoId());
        String problema = problemaDeCobro(p, intent, devueltoAhora);
        if (problema != null) {
            descartarSiSigue(pedidoId, PedidoReembolso.RESERVADO, p.key(), problema);
            throw new ReembolsoException(problema.equals(ReembolsoOnvoService.MSG_MONTO) ? 422 : 409, problema);
        }
        reclamarPost(pedidoId, p.key());
        try {
            OnvoReembolso r = onvoService.crearReembolso(p.intentId(), "Reembolso pedido " + p.numeroPedido(),
                p.key(), p.monto() * CENTIMOS_POR_COLON);
            guardarIdDelRefund(pedidoId, p.key(), r);
            return exigirOk(tx.execute(s -> aplicarRespuesta(pedidoId, r, operador)));
        } catch (HttpClientErrorException e) {
            return rechazoHttp(pedidoId, p.key(), e);
        } catch (RuntimeException e) {
            if (e instanceof ReembolsoException re) throw re;
            log.error("[reembolso] Reembolso ONVO del pedido {} sin respuesta clara: {}", pedidoId, e.getClass().getSimpleName());
            throw new ReembolsoException(502, ReembolsoOnvoService.MSG_EN_DUDA);
        }
    }

    /**
     * El cobro tiene que seguir completo menos lo ya devuelto: intent succeeded (o partially_refunded si ya hay
     * devoluciones), mismo monto original y {@code receivedAmount} entre lo que queda si todas las reservas de los
     * demás pedidos ya salieron y lo que queda si ninguna salió. Cualquier otra cosa es un reembolso que no conocemos.
     * <p>{@code devueltoAhora} es lo devuelto re-leído después de consultar el intent (reembolsos del grupo que
     * completaron después de la instantánea de {@code preparar}); se usa para el piso ({@code minimo}) y para aceptar
     * {@code partially_refunded}; el tope ({@code maximo}) sigue con la instantánea, que es lo que ONVO ya debe.
     */
    private static String problemaDeCobro(Preparado p, Map<?, ?> intent, long devueltoAhora) {
        String status = estadoIntent(intent);
        boolean hayOtros = p.yaDevuelto() > 0 || p.otrosActivos() > 0 || devueltoAhora > 0;
        boolean estadoOk = INTENT_CAPTURADO.equals(status) || (hayOtros && INTENT_PARCIAL.equals(status));
        if (!estadoOk) {
            if ("refunded".equals(status) || INTENT_PARCIAL.equals(status)) return MSG_ONVO_DISTINTO;
            return String.format(ReembolsoOnvoService.MSG_INTENT_NO_SUCCEEDED, status.isBlank() ? "desconocido" : status);
        }
        long total = p.totalPago();
        Pago probe = new Pago();
        probe.setMonto((int) total);
        probe.setMoneda(p.moneda());
        if (!OnvoCobroVerificador.coincide(probe, intent)) return ReembolsoOnvoService.MSG_MONTO;
        Object recibido = intent.get("receivedAmount");
        if (recibido == null) return null;
        try {
            long queda = new java.math.BigDecimal(String.valueOf(recibido)).longValueExact();
            long maximo = (total - p.yaDevuelto()) * CENTIMOS_POR_COLON;
            long conocido = Math.max(p.yaDevuelto() + p.otrosActivos(), devueltoAhora);
            long minimo = (total - conocido) * CENTIMOS_POR_COLON;
            if (queda > maximo || queda < minimo || queda < p.monto() * CENTIMOS_POR_COLON) return MSG_ONVO_DISTINTO;
            return null;
        } catch (ArithmeticException | NumberFormatException e) {
            return MSG_ONVO_DISTINTO;
        }
    }

    /** Ya devuelto del pago + montos de sobreventa + reservas de los demás pedidos del cobro, en este momento. */
    private long devueltoActual(Long pagoId, Long pedidoId) {
        Pago pago = pagoId == null ? null : pagoRepository.findById(pagoId).orElse(null);
        if (pago == null) return 0;
        return (long) nz(pago.getMontoReembolsado()) + nz(pago.getMontoReembolsoPendiente())
            + otrosActivos(pago, pedidoId);
    }

    private static String estadoIntent(Map<?, ?> intent) {
        if (intent == null || intent.isEmpty()) return "";
        Object v = intent.get("status");
        if (v == null) return "";
        String s = String.valueOf(v).toLowerCase(Locale.ROOT).trim();
        return s.length() > 40 ? s.substring(0, 40) : s;
    }

    private Map<?, ?> leerIntent(String intentId) {
        try {
            Map<?, ?> intent = onvoService.obtenerPaymentIntent(intentId);
            return intent == null ? Map.of() : intent;
        } catch (RuntimeException e) {
            log.warn("[reembolso] No se pudo leer el intent {}: {}", OnvoService.enmascarar(intentId), e.getClass().getSimpleName());
            return null;
        }
    }

    private String intentDe(String token) {
        if (token == null || !onvoService.reembolsable(token)) return null;
        Map<?, ?> sesion = onvoService.obtenerCheckoutSession(token);
        String desdeSesion = sesion == null ? null : OnvoCobroVerificador.paymentIntentId(sesion);
        if (desdeSesion != null && !desdeSesion.isBlank()) return desdeSesion;
        Map<?, ?> intent = onvoService.obtenerPaymentIntent(token);
        return intent != null && token.equals(String.valueOf(intent.get("id"))) ? token : null;
    }

    /**
     * RESERVADO → EN_VUELO bajo el lock del pedido, antes del POST: un segundo clic ya no manda otro. La reserva tiene
     * que ser la misma que preparó esta petición (misma clave de idempotencia).
     */
    private void reclamarPost(Long pedidoId, String key) {
        tx.executeWithoutResult(s -> {
            pedidoRepository.findByIdForUpdate(pedidoId)
                .orElseThrow(() -> new ReembolsoException(404, ReembolsoOnvoService.MSG_NO_EXISTE));
            PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId)
                .orElseThrow(() -> new ReembolsoException(409, ReembolsoOnvoService.MSG_CAMBIO));
            if (PedidoReembolso.EN_VUELO.equals(fila.getEstado()) || PedidoReembolso.PENDIENTE.equals(fila.getEstado())) {
                throw new ReembolsoException(409, ReembolsoOnvoService.MSG_EN_DUDA_PREVIO);
            }
            if (!PedidoReembolso.RESERVADO.equals(fila.getEstado()) || !Objects.equals(key, fila.getIdempotencyKey())) {
                throw new ReembolsoException(409, ReembolsoOnvoService.MSG_CAMBIO);
            }
            fila.setEstado(PedidoReembolso.EN_VUELO);
            acceso.guardarFila(fila);
        });
    }

    /**
     * Revisión M1: el id del refund se guarda en una transacción corta propia, apenas responde ONVO y antes de aplicar
     * la respuesta. Si después {@code aplicarRespuesta} se aborta (deadlock, caída), el webhook y la reconsulta igual
     * encuentran la fila por ese id. Solo escribe si la fila sigue siendo la de este POST (misma clave, sin id).
     */
    private void guardarIdDelRefund(Long pedidoId, String key, OnvoReembolso r) {
        if (r == null || r.id() == null || r.id().isBlank()) return;
        try {
            Integer n = tx.execute(s -> reembolsoRepository.guardarIdDelRefund(pedidoId, key, r.id()));
            if (n == null || n == 0) {
                log.warn("[reembolso] Pedido {}: no se guardó el refund {} (la fila ya no es la de este POST)",
                    pedidoId, OnvoService.enmascarar(r.id()));
            }
        } catch (RuntimeException e) {
            log.error("[ALERTA-PAGO] Pedido {}: ONVO creó el refund {} y no se pudo guardar su id: {}", pedidoId,
                OnvoService.enmascarar(r.id()), e.getClass().getSimpleName());
        }
    }

    private Resultado rechazoHttp(Long pedidoId, String key, HttpClientErrorException e) {
        String motivo = OnvoService.motivoOnvo(e.getResponseBodyAsString());
        log.warn("[reembolso] ONVO rechazó el reembolso del pedido {}: {} {}", pedidoId, e.getStatusCode(), motivo);
        int sc = e.getStatusCode().value();
        if (ReembolsoOnvoService.HTTP_NO_DEFINITIVOS.contains(sc)) {
            // Timeout, conflicto o límite: no se sabe si el refund quedó creado. Queda EN_VUELO y no se repite.
            throw new ReembolsoException(502, ReembolsoOnvoService.MSG_EN_DUDA);
        }
        descartarSiSigue(pedidoId, PedidoReembolso.EN_VUELO, key, motivo);
        if (sc == 401 || sc == 403) throw new ReembolsoException(502, ReembolsoOnvoService.MSG_RECHAZO);
        throw new ReembolsoException(422, String.format(MSG_RECHAZO_PAQUETE, motivo));
    }

    /**
     * Aún no se llamó a ONVO (o ONVO rechazó ESTE POST): se descarta la reserva y el pedido vuelve a su estado.
     * Revisión A1: solo si la fila sigue exactamente como la dejó esta petición ({@code esperado} y la misma clave).
     * Si otra petición ya la reclamó (EN_VUELO), ONVO respondió (PENDIENTE/COMPLETADO) o se reservó de nuevo con otra
     * clave, no se toca nada y se responde 409: deshacerla podría dejar PAGADO un pedido cuyo dinero ya salió.
     */
    private void descartarSiSigue(Long pedidoId, String esperado, String key, String motivo) {
        Boolean descartada = tx.execute(s -> {
            Pedido pedido = pedidoRepository.findByIdForUpdate(pedidoId).orElse(null);
            PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
            if (pedido == null || fila == null || !esperado.equals(fila.getEstado())
                    || key == null || !key.equals(fila.getIdempotencyKey())) {
                return false;
            }
            restaurar(pedido, fila, motivo);
            acceso.guardarPedido(pedido);
            acceso.guardarFila(fila);
            return true;
        });
        if (!Boolean.TRUE.equals(descartada)) {
            log.warn("[reembolso] Pedido {}: la reserva cambió mientras se consultaba ONVO; no se descarta", pedidoId);
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_EN_DUDA_PREVIO);
        }
    }

    private static void restaurar(Pedido pedido, PedidoReembolso fila, String motivo) {
        String actual = PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido());
        if (Constants.PEDIDO_REEMBOLSO_PENDIENTE.equals(actual) && fila.getEstadoPedidoPrevio() != null) {
            pedido.setEstadoPedido(fila.getEstadoPedidoPrevio());
        }
        fila.setEstado(PedidoReembolso.RECHAZADO);
        fila.setError(motivo);
    }

    private static Resultado exigirOk(Resultado res) {
        if (res != null && res.status() >= 400) throw new ReembolsoException(res.status(), res.mensaje());
        return res;
    }

    private Resultado aplicarRespuesta(Long pedidoId, OnvoReembolso r, String operador) {
        Ctx c = bloquear(pedidoId);
        PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId)
            .orElseThrow(() -> new ReembolsoException(404, ReembolsoOnvoService.MSG_NO_EXISTE));
        return aplicar(c, fila, r, operador);
    }

    private Resultado aplicar(Ctx c, PedidoReembolso fila, OnvoReembolso r, String operador) {
        if (r.id() != null) fila.setOnvoReembolsoId(r.id());
        String status = r.status() == null ? "" : r.status().toLowerCase(Locale.ROOT);
        switch (status) {
            case REFUND_EXITOSO -> {
                completar(c, fila, operador);
                return new Resultado(200, MSG_OK_PAQUETE, c.pedido().getEstadoPedido(), c.pago().getEstadoPago());
            }
            case "failed" -> {
                if (!PedidoReembolso.COMPLETADO.equals(fila.getEstado())) {
                    restaurar(c.pedido(), fila, "ONVO informa que el reembolso falló.");
                    acceso.guardarPedido(c.pedido());
                    acceso.guardarFila(fila);
                }
                return new Resultado(502, ReembolsoOnvoService.MSG_RECHAZO, c.pedido().getEstadoPedido(), c.pago().getEstadoPago());
            }
            default -> {
                if (!PedidoReembolso.COMPLETADO.equals(fila.getEstado())) fila.setEstado(PedidoReembolso.PENDIENTE);
                acceso.guardarFila(fila);
                return new Resultado(202, ReembolsoOnvoService.MSG_PROCESANDO, c.pedido().getEstadoPedido(), c.pago().getEstadoPago());
            }
        }
    }

    /**
     * Devolución confirmada de ESTE pedido: cancelado, stock repuesto, crédito del negocio revertido y retención
     * cerrada, solo de este pedido. El pago pasa a REEMBOLSADO únicamente cuando lo devuelto llega al total cobrado.
     * Idempotente (un webhook tardío o una resolución repetida no suma dos veces).
     */
    private void completar(Ctx c, PedidoReembolso fila, String operador) {
        if (PedidoReembolso.COMPLETADO.equals(fila.getEstado())) return;
        Pedido pedido = c.pedido();
        Pago pago = c.pago();
        long nuevo = (long) nz(pago.getMontoReembolsado()) + fila.getMonto();
        if (nuevo > pago.getMonto()) throw new ReembolsoException(409, MSG_EXCEDE);
        String previo = fila.getEstadoPedidoPrevio() != null ? fila.getEstadoPedidoPrevio() : pedido.getEstadoPedido();
        fila.setEstado(PedidoReembolso.COMPLETADO);
        fila.setError(null);
        pago.setMontoReembolsado((int) nuevo);
        if (nuevo == pago.getMonto()) pago.setEstadoPago(Constants.PAGO_REEMBOLSADO);
        pedido.setEstadoPedido(Constants.PEDIDO_CANCELADO);
        stockService.reponerSiCorresponde(this, pedido, quien(operador));
        // B1-4: bloquea la retención antes de revertir (mismo criterio que el reembolso total de un solo negocio).
        com.hotclick.service.RetencionOnvoBloqueo.tomar(retencionRepo, entityManager, pedido.getId());
        boolean ventaRevertida = ReversaVentaNegocio.revertir(pedido, obligacionFactura, walletCredit);
        cerrarRetencion(pedido);
        acceso.guardarPedido(pedido);
        acceso.guardarPago(pago);
        acceso.guardarFila(fila);
        if (correoAviso != null) {
            correoAviso.reembolsoCompletado(pedido, pago, ReembolsoOnvoService.esSinpeOnvo(pago),
                com.hotclick.service.email.ReembolsoCorreoAviso.motivoDe(previo), ventaRevertida, fila.getMonto());
        }
        log.info("[reembolso] Pedido {} reembolsado por ₡{} (paquete de una compra con varios negocios); devuelto {} de {}",
            pedido.getId(), fila.getMonto(), nuevo, pago.getMonto());
    }

    private void cerrarRetencion(Pedido pedido) {
        if (retencionRepo == null || pedido.getId() == null) return;
        retencionRepo.findByPedidoId(pedido.getId()).ifPresent(r -> {
            if (r.reembolsada()) return;
            r.setEstado(com.hotclick.model.PedidoRetencionOnvo.REEMBOLSADA);
            ReembolsoPorPedidoAcceso.guardarRetencion(retencionRepo, r);
        });
    }

    // ---------------------------------------------------------------- resolución manual (admin) y webhook

    /**
     * DEVUELTO / NO_DEVUELTO sobre UN pedido: nunca marca reembolsado el total del grupo. Mismas verificaciones contra
     * ONVO que el reembolso del cobro completo (un refund fallido no se puede marcar devuelto, uno exitoso no se
     * puede marcar no devuelto).
     */
    public Resultado resolverManual(Long pedidoId, ResolucionManual resolucion, boolean confirmado, String operador) {
        if (resolucion == null) throw new ReembolsoException(400, "Falta el resultado (DEVUELTO o NO_DEVUELTO).");
        if (resolucion == ResolucionManual.DEVUELTO && !confirmado) {
            throw new ReembolsoException(400, ReembolsoOnvoService.MSG_MANUAL_SIN_CONFIRMAR);
        }
        String refundId = tx.execute(s -> refundIdDe(pedidoId));
        String verificado = null;
        if (refundId != null) {
            if (resolucion == ResolucionManual.DEVUELTO) bloquearSiOnvoDiceNoDevuelto(refundId);
            else verificado = verificarNoDevuelto(refundId);
        }
        final String refundVerificado = verificado;
        return tx.execute(st -> resolverBloqueado(pedidoId, resolucion, refundVerificado, quien(operador)));
    }

    private String refundIdDe(Long pedidoId) {
        PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
        return fila == null ? null : fila.getOnvoReembolsoId();
    }

    /** Parte transaccional de la resolución manual, con el grupo bloqueado. */
    private Resultado resolverBloqueado(Long pedidoId, ResolucionManual resolucion, String refundVerificado, String quien) {
        Ctx c = bloquear(pedidoId);
        PedidoReembolso fila = filaPendienteDeResolver(c, pedidoId);
        String guardada = resolucion.name();
        String mensaje;
        if (resolucion == ResolucionManual.DEVUELTO) {
            completar(c, fila, quien);
            mensaje = ReembolsoOnvoService.MSG_MANUAL_DEVUELTO;
        } else {
            guardada = marcarNoDevuelto(c, fila, refundVerificado);
            mensaje = ReembolsoOnvoService.MSG_MANUAL_NO_DEVUELTO;
        }
        fila.setResueltoPor(quien);
        fila.setResolucion(guardada);
        acceso.guardarFila(fila);
        log.info("[reembolso] Pedido {} resuelto a mano (solo este paquete): {}", pedidoId, resolucion);
        return new Resultado(200, mensaje, c.pedido().getEstadoPedido(), c.pago().getEstadoPago());
    }

    /** La fila del pedido tiene que estar MANUAL, PENDIENTE o EN_VUELO; si no hay fila y el cobro completo está pendiente, es legado. */
    private PedidoReembolso filaPendienteDeResolver(Ctx c, Long pedidoId) {
        PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
        if (fila == null) {
            if (c.pago() != null && Constants.PAGO_REEMBOLSO_PENDIENTE.equals(c.pago().getEstadoPago())) {
                throw new ReembolsoException(409, MSG_LEGACY);
            }
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_NO_PENDIENTE);
        }
        String estado = fila.getEstado();
        boolean pendiente = PedidoReembolso.MANUAL.equals(estado) || PedidoReembolso.PENDIENTE.equals(estado)
            || PedidoReembolso.EN_VUELO.equals(estado);
        if (!pendiente) throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_NO_PENDIENTE);
        return fila;
    }

    /** NO_DEVUELTO: el refund verificado en ONVO tiene que ser el de la fila; el pedido vuelve a su estado previo. */
    private String marcarNoDevuelto(Ctx c, PedidoReembolso fila, String refundVerificado) {
        if (!Objects.equals(refundVerificado, fila.getOnvoReembolsoId())) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_CAMBIO);
        }
        String guardada = ResolucionManual.NO_DEVUELTO.name();
        if (PedidoReembolso.EN_VUELO.equals(fila.getEstado()) && fila.getOnvoReembolsoId() == null) {
            guardada = RESOLUCION_NO_DEVUELTO_SIN_ID;
        }
        restaurar(c.pedido(), fila, null);
        acceso.guardarPedido(c.pedido());
        return guardada;
    }

    private void bloquearSiOnvoDiceNoDevuelto(String refundId) {
        if (!onvoService.reembolsable(refundId)) return;
        OnvoReembolso r;
        try {
            r = onvoService.obtenerReembolso(refundId);
        } catch (RuntimeException e) {
            return;
        }
        if (r == null || !refundId.equals(r.id()) || r.status() == null) return;
        if (esFallido(r.status())) throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_ONVO_NO_DEVUELTO);
    }

    private String verificarNoDevuelto(String refundId) {
        if (!onvoService.reembolsable(refundId)) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_NO_VERIFICADO);
        }
        OnvoReembolso r;
        try {
            r = onvoService.obtenerReembolso(refundId);
        } catch (RuntimeException e) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_NO_VERIFICADO);
        }
        if (r == null || !refundId.equals(r.id()) || r.status() == null) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_NO_VERIFICADO);
        }
        if (esFallido(r.status())) return refundId;
        if (esExitoso(r.status())) {
            throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_ONVO_SI_DEVUELTO);
        }
        throw new ReembolsoException(409, ReembolsoOnvoService.MSG_MANUAL_NO_VERIFICADO);
    }

    private static boolean esExitoso(String status) {
        return status != null && REFUND_EXITOSO.equals(status.toLowerCase(Locale.ROOT).trim());
    }

    private static boolean esFallido(String status) {
        String st = status.toLowerCase(Locale.ROOT);
        return "failed".equals(st) || "canceled".equals(st) || "cancelled".equals(st);
    }

    /** Webhook {@code refund.*} de un reembolso por pedido. NO_ENCONTRADO si el refund no es de ninguna fila. */
    public WebhookResultado resolverPorWebhook(String refundId) {
        PedidoReembolso leida = reembolsoRepository.findByOnvoReembolsoId(refundId).orElse(null);
        if (leida == null) return WebhookResultado.NO_ENCONTRADO;
        OnvoReembolso r = onvoService.obtenerReembolso(refundId);
        if (r == null || !refundId.equals(r.id())) return WebhookResultado.NO_CONSULTABLE;
        Long pedidoId = leida.getPedidoId();
        return tx.execute(s -> {
            Ctx c = bloquear(pedidoId);
            PedidoReembolso fila = reembolsoRepository.findByPedidoId(pedidoId).orElse(null);
            if (fila == null || !refundId.equals(fila.getOnvoReembolsoId())) return WebhookResultado.NO_ENCONTRADO;
            if (!PedidoReembolso.PENDIENTE.equals(fila.getEstado()) && !PedidoReembolso.EN_VUELO.equals(fila.getEstado())) {
                if (!PedidoReembolso.COMPLETADO.equals(fila.getEstado()) && esExitoso(r.status())) {
                    // Revisión A1: ONVO devolvió la plata pero la app tiene el reembolso descartado. No se responde
                    // 2xx en silencio: alerta y 409 para que ONVO reintente mientras un admin lo revisa.
                    log.error("[ALERTA-PAGO] Pedido {}: ONVO confirma el refund {} pero la fila está {}; revisar a mano",
                        pedidoId, OnvoService.enmascarar(refundId), fila.getEstado());
                    return WebhookResultado.PENDIENTE;
                }
                return WebhookResultado.YA_RESUELTO;
            }
            Resultado res = aplicar(c, fila, r, "webhook ONVO");
            return res.status() == 202 ? WebhookResultado.PENDIENTE : WebhookResultado.RESUELTO;
        });
    }
}
