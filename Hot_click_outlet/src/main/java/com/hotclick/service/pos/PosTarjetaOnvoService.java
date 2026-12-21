package com.hotclick.service.pos;

import com.hotclick.model.Pago;
import com.hotclick.model.PosQrSesion;
import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.payment.OnvoCobroVerificador;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Tarjeta (Apple Pay y Google Pay incluidos) del QR de caja por la página de pago hospedada de ONVO.
 * <ul>
 *   <li>El cliente escanea el QR, toca «Pagar con tarjeta» y el servidor crea una sesión de checkout de ONVO por el
 *       total exacto de la sesión; el id queda en {@code stripe_session_id} con el prefijo {@value #PREFIJO_ONVO_CS}.</li>
 *   <li>El pago se confirma solo releyendo por GET la sesión y su intent (pagada, mismo modo que la llave, monto y
 *       moneda exactos); nunca por el cuerpo del webhook ni por el navegador. Cierra la misma venta que el SINPE
 *       ({@code PosQrVentaService#completarSiPagoPasarela}), con un solo cierre por sesión.</li>
 *   <li>Cancelar o vencer exige que ONVO confirme la sesión expirada sin cobro; si no, la sesión sigue pendiente
 *       (fail-closed) para no dejar una página de pago viva sin venta.</li>
 * </ul>
 */
@Service
public class PosTarjetaOnvoService {

    private static final Logger log = LoggerFactory.getLogger(PosTarjetaOnvoService.class);

    /** Prefijo del id de la sesión de checkout en {@code stripe_session_id} (el del intent SINPE es {@code ONVOPI:}). */
    public static final String PREFIJO_ONVO_CS = "ONVOCS:";

    public static final String MSG_NO_DISPONIBLE = "El pago con tarjeta no está disponible por ahora. Cobrá con otro método.";
    public static final String MSG_ABIERTO_SINPE = "Hay un cobro SINPE abierto; esperá o generá un QR nuevo.";
    public static final String MSG_NO_CERRADA = "No se pudo cerrar el pago con tarjeta anterior en ONVO; esperá unos segundos.";
    public static final String MSG_CONCURRENTE = "Otro pago se inició para este cobro al mismo tiempo; recargá la página.";
    public static final String MSG_LIGADA_A_PEDIDO = "Este cobro ya se está pagando desde la tienda.";
    static final String MSG_TIENDA_NO_VENDE = "Esta tienda no puede recibir pagos por ahora.";
    static final String ORIGEN_POS_QR = "pos-qr";

    /** M2: el sondeo público relee ONVO a lo sumo una vez por este intervalo y por sesión. */
    static final java.time.Duration INTERVALO_SONDEO = java.time.Duration.ofSeconds(12);
    private static final int MAX_CACHE = 2_000;
    private record LecturaCacheada(Lectura lectura, java.time.Instant en) { }
    private final java.util.concurrent.ConcurrentHashMap<String, LecturaCacheada> ultimaLectura = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> alertadas = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Resultado del webhook {@code checkout-session.succeeded} para una sesión de caja. */
    public enum ResultadoWebhook { NO_ES_POS, PAGADO, DUPLICADO, NO_PAGADO, DATOS_DISTINTOS, FUERA_DE_PLAZO, NO_CONSULTABLE }

    @Autowired private PosQrSesionRepository posQrRepo;
    @Autowired(required = false) private OnvoService onvoService;
    @Autowired(required = false) private OnvoPaymentProvider provider;

    @Value("${app.url:https://hotclick.lat}")
    private String appUrl;

    private volatile Clock clock = Clock.system(Constants.ZONA_CR);

    void setClock(Clock c) { this.clock = Objects.requireNonNull(c); }
    void setRepoParaTest(PosQrSesionRepository r) { this.posQrRepo = r; }
    void setOnvoParaTest(OnvoService o) { this.onvoService = o; }
    void setProviderParaTest(OnvoPaymentProvider p) { this.provider = p; }
    void setAppUrlParaTest(String u) { this.appUrl = u; }

    public static boolean esCheckoutOnvo(String pasarelaId) {
        return pasarelaId != null && pasarelaId.startsWith(PREFIJO_ONVO_CS) && pasarelaId.length() > PREFIJO_ONVO_CS.length();
    }

    static String checkoutIdDe(PosQrSesion sesion) {
        if (sesion == null) return null;
        String p = sesion.getStripeSessionId();
        if (p == null || !esCheckoutOnvo(p)) return null;
        return p.substring(PREFIJO_ONVO_CS.length());
    }

    /** ONVO real y disponible (fail-closed: sin ONVO o en modo simulado no se ofrece tarjeta). */
    public boolean disponible() {
        OnvoService o = onvoService;
        return o != null && provider != null && o.isPagosDisponibles() && !o.isMockMode();
    }

    /** Crea la sesión de checkout en ONVO y devuelve la URL de su página de pago. */
    public Map<String, Object> iniciar(String token) {
        PosQrSesion sesion = posQrRepo.findByTokenConEmpresa(token)
            .orElseThrow(() -> new java.util.NoSuchElementException("QR no encontrado"));
        if (!"PENDIENTE".equals(sesion.getEstado())) {
            throw new IllegalStateException("El cobro ya no está pendiente");
        }
        if (!PosQrVentaService.estaVigente(sesion, LocalDateTime.now(clock))) {
            throw new java.util.NoSuchElementException("El QR ha expirado");
        }
        if (sesion.getEmpresa() == null || !"ACTIVO".equals(sesion.getEmpresa().getEstadoEmpresa())) {
            throw new IllegalStateException(MSG_TIENDA_NO_VENDE);
        }
        if (!PosQrMetodos.habilitado(sesion, PosQrMetodos.TARJETA)) {
            throw new IllegalStateException("Este cobro no acepta tarjeta");
        }
        if (sesion.getPedidoId() != null) {
            // M4: ya ligada a un pedido de tienda; un cobro acá sumaría al turno sin pagar ese pedido.
            throw new IllegalStateException(MSG_LIGADA_A_PEDIDO);
        }
        Integer total = sesion.getTotal();
        OnvoService onvo = onvoService;
        if (onvo == null || !disponible() || total == null || total <= 0) {
            throw new IllegalStateException(MSG_NO_DISPONIBLE);
        }
        String previoId = sesion.getStripeSessionId();
        if (PosSinpeOnvoService.esIntentOnvo(previoId)) {
            throw new IllegalStateException(MSG_ABIERTO_SINPE);
        }
        String previo = checkoutIdDe(sesion);
        if (previo != null && !expirar(previo)) {
            throw new IllegalStateException(MSG_NO_CERRADA);
        }
        String destino = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
        String retorno = destino + "/pos/pago/" + token;
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("origen", ORIGEN_POS_QR);
        metadata.put("posQrSesionId", String.valueOf(sesion.getId()));
        OnvoService.OnvoCheckoutSession cs = onvo.crearCheckoutSession(total,
            "Cobro POS " + PosQrMetodos.numeroCobro(sesion), retorno + "?resultado=exito", retorno + "?resultado=cancelado", null, metadata);
        PosQrVentaService.elegirMetodo(sesion, PosQrMetodos.TARJETA);
        ligarOExpirar(sesion, previoId, cs.id());
        log.info("[POS-TARJETA-ONVO] Checkout creado sesion={}", sesion.getId());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("url", cs.url());
        r.put("monto", total);
        r.put("moneda", "CRC");
        return r;
    }

    /**
     * A1: guarda el checkout con un UPDATE condicional (misma sesión PENDIENTE, sin pedido y con el id que se leyó
     * antes de llamar a ONVO). Si otro pedido concurrente ganó, o el guardado falla, el checkout recién creado se
     * expira en ONVO para que nadie lo pague, y se responde 409.
     */
    private void ligarOExpirar(PosQrSesion sesion, String previoId, String checkoutId) {
        String nuevo = PREFIJO_ONVO_CS + checkoutId;
        int filas;
        try {
            filas = posQrRepo.ligarPasarelaSiSinCambios(sesion.getId(), previoId == null ? "" : previoId, nuevo,
                sesion.getMetodoPago(), sesion.getFechaExpiracion());
        } catch (RuntimeException e) {
            expirarHuerfano(checkoutId);
            throw e;
        }
        if (filas != 1) {
            log.warn("[POS-TARJETA-ONVO] Sesión {} cambió mientras se creaba el checkout; se descarta el nuevo", sesion.getId());
            expirarHuerfano(checkoutId);
            throw new IllegalStateException(MSG_CONCURRENTE);
        }
        sesion.setStripeSessionId(nuevo);
    }

    /** Checkout creado en ONVO que no quedó ligado a la venta: se expira; si ONVO no lo confirma, alerta. */
    private void expirarHuerfano(String checkoutId) {
        if (!expirar(checkoutId)) {
            log.error("[ALERTA-PAGO] Checkout POS sin ligar y sin expirar en ONVO: {}", OnvoService.enmascarar(checkoutId));
        }
    }

    /**
     * A1: id de la sesión de caja de un checkout que no está ligado a ninguna sesión (pisado por una carrera o
     * cobrado tras cancelar). Se relee el checkout por GET; solo cuenta si ONVO lo marca pagado y con
     * {@code metadata.origen=pos-qr}. null si no es de caja, no está pagado o ONVO no responde.
     */
    public Long sesionPosDeCheckoutHuerfano(String checkoutId) {
        OnvoService o = onvoService;
        if (o == null || checkoutId == null || o.isMockMode() || !o.isPagosDisponibles()) return null;
        Map<?, ?> cs;
        try {
            cs = o.obtenerCheckoutSession(checkoutId);
        } catch (RuntimeException e) {
            log.warn("[POS-TARJETA-ONVO] No se pudo releer el checkout sin sesión: {}", e.getClass().getSimpleName());
            return null;
        }
        if (cs == null || !"paid".equalsIgnoreCase(String.valueOf(cs.get("paymentStatus")))) return null;
        Object meta = cs.get("metadata");
        if (!(meta instanceof Map<?, ?> m) || !ORIGEN_POS_QR.equals(String.valueOf(m.get("origen")))) return null;
        try {
            return Long.valueOf(String.valueOf(m.get("posQrSesionId")).trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /** Expira el checkout en ONVO; true solo si ONVO lo confirma expirado y sin cobro. */
    boolean expirar(String checkoutId) {
        OnvoPaymentProvider p = provider;
        if (p == null) return false;
        try {
            return p.expirarSesionParaCancelar(checkoutId);
        } catch (RuntimeException e) {
            log.warn("[POS-TARJETA-ONVO] Expire falló: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    /** Cierra el checkout de la sesión (cancelar de la caja). true = no queda página de pago viva. */
    public boolean cerrar(PosQrSesion sesion) {
        String id = checkoutIdDe(sesion);
        return id == null || expirar(id);
    }

    public enum Lectura { PAGADO, ESPERANDO, DATOS_DISTINTOS, NO_CONSULTABLE }

    /**
     * M2: para el sondeo público (y el barrido). Relee ONVO a lo sumo una vez cada {@link #INTERVALO_SONDEO} por
     * checkout; entre tanto devuelve la última lectura. PAGADO nunca se cachea en contra: si la última fue PAGADO,
     * se devuelve igual (cerrar es idempotente). El webhook usa {@link #leer} sin caché.
     */
    public Lectura leerParaSondeo(PosQrSesion sesion) {
        String id = checkoutIdDe(sesion);
        if (id == null) return Lectura.NO_CONSULTABLE;
        java.time.Instant ahora = clock.instant();
        LecturaCacheada previa = ultimaLectura.get(id);
        if (previa != null && previa.en().plus(INTERVALO_SONDEO).isAfter(ahora)) {
            return previa.lectura();
        }
        Lectura l = leer(sesion);
        if (ultimaLectura.size() >= MAX_CACHE) ultimaLectura.clear();
        ultimaLectura.put(id, new LecturaCacheada(l, ahora));
        return l;
    }

    /** Relee la sesión y el intent por GET; PAGADO solo si estado, monto, moneda y modo coinciden. */
    public Lectura leer(PosQrSesion sesion) {
        String id = checkoutIdDe(sesion);
        OnvoService o = onvoService;
        if (id == null || o == null || o.isMockMode() || !o.isPagosDisponibles() || sesion.getTotal() == null) {
            return Lectura.NO_CONSULTABLE;
        }
        Map<?, ?> cs;
        Map<?, ?> intent;
        try {
            cs = o.obtenerCheckoutSession(id);
            if (cs == null || cs.isEmpty()) return Lectura.NO_CONSULTABLE;
            String intentId = OnvoCobroVerificador.paymentIntentId(cs);
            if (intentId == null || intentId.isBlank()) return Lectura.ESPERANDO;
            intent = o.obtenerPaymentIntent(intentId);
        } catch (RuntimeException e) {
            log.warn("[POS-TARJETA-ONVO] Reconsulta falló sesion={}: {}", sesion.getId(), e.getClass().getSimpleName());
            return Lectura.NO_CONSULTABLE;
        }
        Pago esperado = new Pago();
        esperado.setMonto(sesion.getTotal());
        esperado.setMoneda("CRC");
        return switch (OnvoCobroVerificador.decidir(esperado, cs, intent, o.modoEsperado())) {
            case ACEPTAR -> Lectura.PAGADO;
            case RECHAZAR_MONTO, RECHAZAR_MODO -> {
                // M2: una sola alerta por checkout (el sondeo repite la lectura).
                if (alertadas.size() >= MAX_CACHE) alertadas.clear();
                if (alertadas.add(id)) {
                    log.error("[ALERTA-PAGO] Cobro POS {}: ONVO devolvió otro monto, moneda o modo; no se confirma", sesion.getId());
                }
                yield Lectura.DATOS_DISTINTOS;
            }
            default -> Lectura.ESPERANDO;
        };
    }
}
