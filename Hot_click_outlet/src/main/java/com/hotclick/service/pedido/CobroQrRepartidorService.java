package com.hotclick.service.pedido;

import com.hotclick.model.CobroQrParada;
import com.hotclick.model.Pago;
import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.repository.CobroQrParadaRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.payment.OnvoCobroVerificador;
import com.hotclick.service.payment.PedidoStatusTokenService;
import com.hotclick.service.pedido.CobroQrParadaEscritor.CobroQrConflictoException;
import com.hotclick.service.pedido.RutaEntregaService.CobroQrPublico;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * M-QR: «Cobrar por QR» en la ruta del repartidor. Para una parada con efectivo pendiente crea (o reutiliza si sigue
 * vigente) un enlace de pago de ONVO por el monto exacto; el comprador paga directo a ONVO.
 *
 * <ul>
 *   <li>El enlace del repartidor es público por token: parada de la ruta del token, ruta activa (no revocada ni
 *       vencida); si no, el mismo vacío que el resto (404 idéntico).</li>
 *   <li>El pago se confirma solo por GET a ONVO (sesión pagada, intent succeeded, mismo modo, monto y moneda), desde
 *       el webhook o la conciliación; nunca desde el navegador.</li>
 *   <li>Sin doble cobro: con el efectivo confirmado no se crea QR; con un QR abierto no se confirma efectivo ni se
 *       cierra la parada hasta que ONVO confirme la expiración (cancelar o vencer).</li>
 *   <li>Las llamadas a ONVO van fuera de la transacción; las escrituras, en {@link CobroQrParadaEscritor}.</li>
 * </ul>
 */
@Service
public class CobroQrRepartidorService {

    private static final Logger log = LoggerFactory.getLogger(CobroQrRepartidorService.class);

    static final String TIPO_METADATA = "COBRO_QR_REPARTIDOR";
    static final int LOTE_CONCILIACION = 50;
    static final String MSG_NO_DISPONIBLE_ONVO = "El cobro por QR no está disponible ahora. Cobrá en efectivo.";
    static final String MSG_ONVO_SIN_RESPUESTA = "ONVO no respondió. Probá de nuevo en un momento.";
    static final String MSG_QR_ANTERIOR = "El QR anterior todavía no se pudo cerrar en ONVO. Probá de nuevo en un momento.";
    static final String MSG_YA_PAGO = "El comprador ya pagó por QR: solo hay que entregar.";
    static final String MSG_CANCELAR_SIN_CONFIRMAR = "ONVO no confirmó la cancelación; el QR sigue abierto. Probá de nuevo.";

    /** Resultado del webhook checkout-session.succeeded para una sesión. */
    public enum ResultadoWebhook { NO_ES_COBRO_QR, PAGADO, DUPLICADO, CONFLICTO, NO_PAGADO, DATOS_DISTINTOS, NO_CONSULTABLE }

    private final CobroQrParadaEscritor escritor;
    private final CobroQrParadaRepository repo;
    private final OnvoService onvo;
    private final OnvoPaymentProvider provider;
    private final String appUrl;

    @Autowired(required = false)
    private PedidoStatusTokenService statusTokens;

    private Supplier<LocalDateTime> reloj = () -> LocalDateTime.now(Constants.ZONA_CR);

    public CobroQrRepartidorService(CobroQrParadaEscritor escritor, CobroQrParadaRepository repo, OnvoService onvo,
                                    OnvoPaymentProvider provider,
                                    @Value("${app.url:https://hotclick.lat}") String appUrl) {
        this.escritor = escritor;
        this.repo = repo;
        this.onvo = onvo;
        this.provider = provider;
        this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    }

    void setRelojParaTest(Supplier<LocalDateTime> r) { this.reloj = r; }

    void setStatusTokensParaTest(PedidoStatusTokenService s) { this.statusTokens = s; }

    /** Vacío = token o parada inválidos (404). 409 / 429 con el motivo para el repartidor. */
    public Optional<CobroQrPublico> crear(String token, Long pedidoId) {
        LocalDateTime ahora = reloj.get();
        Optional<CobroQrParadaEscritor.Prevalidacion> pre = escritor.prevalidar(token, pedidoId, ahora);
        if (pre.isEmpty()) return Optional.empty();
        CobroQrParadaEscritor.Prevalidacion v = pre.get();
        if (v.vigente() != null) return Optional.of(v.vigente());
        if (!onvo.isPagosDisponibles()) throw new CobroQrConflictoException(MSG_NO_DISPONIBLE_ONVO);
        if (v.vencidoId() != null && !cerrarEnOnvo(v.vencidoId(), v.vencidoSesion(), CobroQrParada.EXPIRADO)) {
            throw new CobroQrConflictoException(MSG_QR_ANTERIOR);
        }
        OnvoService.OnvoCheckoutSession sesion;
        try {
            sesion = onvo.crearCheckoutSession(v.monto(), "Pedido HOTCLICK " + v.numeroPedido(),
                urlExito(v.numeroPedido()), appUrl + "/pago/cancelado?order=" + v.numeroPedido(), null,
                Map.of("tipo", TIPO_METADATA, "pedidoId", String.valueOf(v.pedidoId())));
        } catch (RuntimeException e) {
            log.warn("[cobro-qr] ONVO no creó la sesión pedido={}: {}", v.pedidoId(), e.getClass().getSimpleName());
            throw new CobroQrConflictoException(MSG_ONVO_SIN_RESPUESTA);
        }
        try {
            return Optional.of(escritor.registrar(token, pedidoId, v.monto(), sesion, ahora));
        } catch (RuntimeException e) {
            // La sesión ya existe en ONVO pero no quedó registrada: se expira para que nadie la pueda pagar.
            expirarSinRegistro(sesion.id());
            if (e instanceof CobroQrConflictoException) throw e;
            if (e instanceof org.springframework.dao.DataIntegrityViolationException) {
                throw new CobroQrConflictoException(CobroQrParadaEscritor.MSG_YA_ABIERTO);
            }
            throw e;
        }
    }

    /** false = token o parada inválidos (404). 409 si no hay QR abierto, si ya se pagó o si ONVO no confirma. */
    public boolean cancelar(String token, Long pedidoId) {
        Optional<CobroQrParadaEscritor.Abierto> abierto = escritor.abiertoDeParada(token, pedidoId);
        if (abierto.isEmpty()) return false;
        if (cerrarEnOnvo(abierto.get().id(), abierto.get().sesion(), CobroQrParada.CANCELADO)) return true;
        boolean pagado = repo.findById(abierto.get().id()).map(CobroQrParada::pagado).orElse(false);
        throw new CobroQrConflictoException(pagado ? MSG_YA_PAGO : MSG_CANCELAR_SIN_CONFIRMAR);
    }

    /** Webhook checkout-session.succeeded: idempotente; NO_ES_COBRO_QR si la sesión no es de un QR de repartidor. */
    public ResultadoWebhook confirmarPorWebhook(String sessionId) {
        if (sessionId == null) return ResultadoWebhook.NO_ES_COBRO_QR;
        CobroQrParada c = repo.findByOnvoSessionId(sessionId).orElse(null);
        if (c == null) return ResultadoWebhook.NO_ES_COBRO_QR;
        if (c.pagado()) return ResultadoWebhook.DUPLICADO;
        return verificarYConfirmar(c);
    }

    /** Red de seguridad si el webhook se pierde: confirma lo pagado y cierra en ONVO lo vencido sin pagar. */
    public void conciliarUno(Long id) {
        CobroQrParada c = repo.findById(id).orElse(null);
        if (c == null || !c.abierto()) return;
        ResultadoWebhook r = verificarYConfirmar(c);
        if (r == ResultadoWebhook.NO_PAGADO && !c.vigenteEn(reloj.get())) {
            cerrarEnOnvo(c.getId(), c.getOnvoSessionId(), CobroQrParada.EXPIRADO);
        }
    }

    public List<Long> idsAbiertosLote() {
        return repo.findByEstadoOrderByCreadoEnAsc(CobroQrParada.CREADO, PageRequest.of(0, LOTE_CONCILIACION))
            .stream().map(CobroQrParada::getId).toList();
    }

    /** Relee la sesión y su intent por GET; solo con todo coincidiendo se confirma. */
    ResultadoWebhook verificarYConfirmar(CobroQrParada c) {
        if (!onvo.isPagosDisponibles()) return ResultadoWebhook.NO_CONSULTABLE;
        Map<?, ?> sesion;
        Map<?, ?> intent;
        String intentId;
        try {
            sesion = onvo.obtenerCheckoutSession(c.getOnvoSessionId());
            if (sesion == null || sesion.isEmpty()) return ResultadoWebhook.NO_CONSULTABLE;
            intentId = OnvoCobroVerificador.paymentIntentId(sesion);
            if (intentId == null || intentId.isBlank()) return ResultadoWebhook.NO_PAGADO;
            intent = onvo.obtenerPaymentIntent(intentId);
        } catch (RuntimeException e) {
            log.warn("[cobro-qr] Reconsulta a ONVO falló id={}: {}", c.getId(), e.getClass().getSimpleName());
            return ResultadoWebhook.NO_CONSULTABLE;
        }
        Pago esperado = new Pago();
        esperado.setMonto(c.getMontoCrc());
        esperado.setMoneda("CRC");
        switch (OnvoCobroVerificador.decidir(esperado, sesion, intent, onvo.modoEsperado())) {
            case ACEPTAR -> {
                return switch (escritor.confirmarPago(c.getId(), intentId, reloj.get())) {
                    case PAGADO -> ResultadoWebhook.PAGADO;
                    case DUPLICADO -> ResultadoWebhook.DUPLICADO;
                    case CONFLICTO -> ResultadoWebhook.CONFLICTO;
                };
            }
            case RECHAZAR_MONTO, RECHAZAR_MODO -> {
                log.error("[ALERTA-PAGO] Cobro por QR {}: ONVO devolvió otro monto, moneda o modo; no se confirma", c.getId());
                return ResultadoWebhook.DATOS_DISTINTOS;
            }
            default -> {
                return ResultadoWebhook.NO_PAGADO;
            }
        }
    }

    /**
     * Expira la sesión en ONVO y, solo si ONVO confirma expirada y sin cobro, cierra el QR. Si ONVO no confirma, relee
     * por si se pagó justo antes (lo deja confirmado) y devuelve false: el QR sigue bloqueando el efectivo.
     */
    private boolean cerrarEnOnvo(Long id, String sesion, String estadoFinal) {
        boolean expirada;
        try {
            expirada = provider.expirarSesionParaCancelar(sesion);
        } catch (RuntimeException e) {
            log.warn("[cobro-qr] Expire falló id={}: {}", id, e.getClass().getSimpleName());
            return false;
        }
        if (!expirada) {
            repo.findById(id).filter(CobroQrParada::abierto).ifPresent(this::verificarYConfirmar);
            return false;
        }
        return escritor.cerrarSinCobro(id, estadoFinal, reloj.get());
    }

    private void expirarSinRegistro(String sesion) {
        try {
            if (!provider.expirarSesionParaCancelar(sesion)) {
                log.error("[ALERTA-PAGO] Sesión de cobro QR sin registrar y ONVO no confirmó la expiración: {}",
                    OnvoService.enmascarar(sesion));
            }
        } catch (RuntimeException e) {
            log.error("[ALERTA-PAGO] No se pudo expirar la sesión de cobro QR sin registrar {}: {}",
                OnvoService.enmascarar(sesion), e.getClass().getSimpleName());
        }
    }

    private String urlExito(String numeroPedido) {
        String url = appUrl + "/pago/exito?order=" + numeroPedido;
        if (statusTokens == null) return url;
        return url + "&st=" + URLEncoder.encode(statusTokens.emitir(numeroPedido), StandardCharsets.UTF_8);
    }
}
