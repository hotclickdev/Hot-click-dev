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
    static final String MSG_TIENDA_NO_VENDE = "Esta tienda no puede recibir pagos por ahora.";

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
        String p = sesion == null ? null : sesion.getStripeSessionId();
        return esCheckoutOnvo(p) ? p.substring(PREFIJO_ONVO_CS.length()) : null;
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
        Integer total = sesion.getTotal();
        if (!disponible() || total == null || total <= 0) {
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
        metadata.put("origen", "pos-qr");
        metadata.put("posQrSesionId", String.valueOf(sesion.getId()));
        OnvoService.OnvoCheckoutSession cs = onvoService.crearCheckoutSession(total,
            "Cobro POS " + PosQrMetodos.numeroCobro(sesion), retorno + "?resultado=exito", retorno + "?resultado=cancelado", null, metadata);
        PosQrVentaService.elegirMetodo(sesion, PosQrMetodos.TARJETA);
        sesion.setStripeSessionId(PREFIJO_ONVO_CS + cs.id());
        try {
            posQrRepo.save(sesion);
        } catch (RuntimeException e) {
            // La sesión ya existe en ONVO pero no quedó ligada a la venta: se expira para que nadie la pague.
            try { expirar(cs.id()); } catch (RuntimeException ignorado) { log.error("[ALERTA-PAGO] Sesión POS sin ligar y sin expirar"); }
            throw e;
        }
        log.info("[POS-TARJETA-ONVO] Checkout creado sesion={}", sesion.getId());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("url", cs.url());
        r.put("monto", total);
        r.put("moneda", "CRC");
        return r;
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

    /** Relee la sesión y el intent por GET; PAGADO solo con todo coincidiendo. */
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
                log.error("[ALERTA-PAGO] Cobro POS {}: ONVO devolvió otro monto, moneda o modo; no se confirma", sesion.getId());
                yield Lectura.DATOS_DISTINTOS;
            }
            default -> Lectura.ESPERANDO;
        };
    }
}
