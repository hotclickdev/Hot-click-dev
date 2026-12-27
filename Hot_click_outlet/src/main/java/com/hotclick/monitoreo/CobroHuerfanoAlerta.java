package com.hotclick.monitoreo;

import com.hotclick.service.OnvoService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.sentry.Sentry;
import io.sentry.SentryLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cobro sin registro: ONVO avisa {@code payment-intent.succeeded} de un intent que no corresponde a ningún {@code Pago}
 * nuestro (por ejemplo, la transacción del checkout se revirtió después de crear el intent en ONVO). Antes el webhook
 * respondía 200 y solo dejaba un log informativo: nadie se enteraba.
 *
 * <p>Qué hace: una alerta {@code [ALERTA-PAGO]} por intent (log ERROR + {@code Sentry.captureMessage}, el mismo par que usa
 * INF-03 en {@link OnvoPedidosPendientesJob}) y el contador {@value #METRICA}. El id del intent va enmascarado; el
 * mensaje solo lleva monto, moneda, modo, marcas de origen y fecha; nunca datos del comprador ni secretos.
 *
 * <p>Dedupe: se recuerdan en memoria los últimos {@value #MAX_RECORDADOS} intents durante {@link #VIGENCIA}; un
 * reintento de ONVO del mismo intent no repite la alerta ni suma al contador (el contador cuenta intents huérfanos, no
 * entregas). Es por instancia: un reinicio, o una segunda instancia, puede repetir la alerta UNA vez.
 *
 * <p>Nunca lanza: el aviso es de mejor esfuerzo y no puede cambiar la respuesta del webhook.
 */
@Component
public class CobroHuerfanoAlerta {

    private static final Logger log = LoggerFactory.getLogger(CobroHuerfanoAlerta.class);

    /** Intents huérfanos distintos detectados (una alerta por cada uno). */
    public static final String METRICA = "hotclick.onvo.webhook.intent_huerfano";

    static final int MAX_RECORDADOS = 500;
    static final Duration VIGENCIA = Duration.ofHours(24);

    /**
     * Flujos propios cuyo cobro se resuelve por la sesión de checkout ({@code checkout-session.succeeded}) y nunca deja un
     * {@code Pago} atado al intent: no son huérfanos. Espejo de {@code EnlacePagoOnvoService.TIPO_METADATA},
     * {@code CobroQrRepartidorService.TIPO_METADATA} y {@code PosTarjetaOnvoService.ORIGEN_POS_QR} (los cubre una prueba).
     */
    static final Set<String> TIPOS_OTRO_FLUJO = Set.of("ENLACE_FACTURA_TARDIA", "COBRO_QR_REPARTIDOR");
    static final String ORIGEN_POS_QR = "pos-qr";

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_.\\-]{1,40}");
    private static final Pattern MONEDA = Pattern.compile("[A-Za-z]{3}");
    private static final Pattern MONTO = Pattern.compile("\\d{1,12}(\\.\\d{1,2})?");
    private static final Pattern FECHA = Pattern.compile("[0-9T:.+\\-Z ]{1,40}");

    private final Counter huerfanos;
    private final Clock clock;

    /** Intent (completo, solo en memoria) → instante de la primera alerta. Orden de inserción = más viejo primero. */
    private final Map<String, Long> recordados = new LinkedHashMap<>(64, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > MAX_RECORDADOS;
        }
    };

    @Autowired
    public CobroHuerfanoAlerta(MeterRegistry registry) {
        this(registry, Clock.systemUTC());
    }

    CobroHuerfanoAlerta(MeterRegistry registry, Clock clock) {
        this.huerfanos = Counter.builder(METRICA)
            .description("payment-intent.succeeded de ONVO sin Pago nuestro (cobro sin registro), por intent distinto")
            .register(registry);
        this.clock = clock;
    }

    /**
     * Registra un intent cobrado (confirmado por GET a ONVO) que no tiene {@code Pago}. Devuelve true solo si en esta
     * llamada se emitió la alerta (primera vez del intent en la ventana y no es de otro flujo propio).
     */
    public synchronized boolean registrar(String intentId, Map<?, ?> intent) {
        try {
            if (intentId == null || intentId.isBlank()) return false;
            Map<?, ?> metadata = metadataDe(intent);
            if (esDeOtroFlujo(metadata)) {
                log.debug("[onvo] payment-intent.succeeded de otro flujo propio (sesión de checkout): {}", OnvoService.enmascarar(intentId));
                return false;
            }
            long ahora = clock.millis();
            purgarVencidos(ahora);
            if (recordados.containsKey(intentId)) {
                log.debug("[onvo] Cobro sin registro ya alertado: {}", OnvoService.enmascarar(intentId));
                return false;
            }
            recordados.put(intentId, ahora);
            huerfanos.increment();
            String detalle = detalle(intentId, intent, metadata);
            log.error("[ALERTA-PAGO] {}", detalle);
            avisarSentry("[ALERTA-PAGO] " + detalle);
            return true;
        } catch (RuntimeException e) {
            log.warn("[onvo] No se pudo registrar el cobro sin registro ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    /** Intents recordados ahora (para pruebas del tope de memoria). */
    synchronized int recordadosAhora() {
        return recordados.size();
    }

    private void purgarVencidos(long ahora) {
        long corte = ahora - VIGENCIA.toMillis();
        for (Iterator<Long> it = recordados.values().iterator(); it.hasNext(); ) {
            if (it.next() > corte) break;
            it.remove();
        }
    }

    private String detalle(String intentId, Map<?, ?> intent, Map<?, ?> metadata) {
        return "Cobro ONVO sin registro: llegó payment-intent.succeeded de un intent que no corresponde a ningún pago nuestro."
            + " intent=" + OnvoService.enmascarar(intentId)
            + " montoCentimos=" + monto(valor(intent, "amount"))
            + " moneda=" + moneda(valor(intent, "currency"))
            + " modo=" + token(valor(intent, "mode"))
            + " origen=" + token(valor(metadata, "origen"))
            + " tipo=" + token(valor(metadata, "tipo"))
            + " pedidoId=" + idInterno(valor(metadata, "pedidoId"))
            + " pagoId=" + idInterno(valor(metadata, "pagoId"))
            + " recibido=" + Instant.now(clock)
            + " creadoEnOnvo=" + fecha(valor(intent, "createdAt"))
            + ". Qué hacer: si el cobro es de hace pocos minutos, esperar y revisar si el pedido aparece; si no aparece,"
            + " ubicar el cobro en el panel de ONVO y decidir con el dueño si se reembolsa o se registra a mano.";
    }

    private static void avisarSentry(String texto) {
        try {
            // No-op si Sentry no está inicializado (sin SENTRY_DSN).
            Sentry.captureMessage(texto, SentryLevel.ERROR);
        } catch (RuntimeException e) {
            log.warn("[onvo] Sentry no recibió el aviso de cobro sin registro ({})", e.getClass().getSimpleName());
        }
    }

    private static boolean esDeOtroFlujo(Map<?, ?> metadata) {
        String origen = valor(metadata, "origen");
        String tipo = valor(metadata, "tipo");
        return ORIGEN_POS_QR.equals(origen) || (tipo != null && TIPOS_OTRO_FLUJO.contains(tipo));
    }

    private static Map<?, ?> metadataDe(Map<?, ?> intent) {
        return intent != null && intent.get("metadata") instanceof Map<?, ?> md ? md : Map.of();
    }

    private static String valor(Map<?, ?> m, String campo) {
        Object v = m == null ? null : m.get(campo);
        return v == null ? null : String.valueOf(v);
    }

    // Los valores vienen de ONVO o de la metadata: solo se imprimen si tienen la forma esperada (sin saltos de línea).
    private static String token(String v) {
        return v != null && TOKEN.matcher(v).matches() ? v : "?";
    }

    private static String moneda(String v) {
        return v != null && MONEDA.matcher(v).matches() ? v.toUpperCase(java.util.Locale.ROOT) : "?";
    }

    private static String monto(String v) {
        if (v == null) return "?";
        String s = v.trim();
        if (!MONTO.matcher(s).matches()) return "?";
        return new BigDecimal(s).stripTrailingZeros().toPlainString();
    }

    private static String fecha(String v) {
        return v != null && FECHA.matcher(v).matches() ? v : "?";
    }

    private static String idInterno(String v) {
        if (v == null) return "?";
        try {
            long id = Long.parseLong(v.trim());
            return id > 0 ? String.valueOf(id) : "?";
        } catch (NumberFormatException e) {
            return "?";
        }
    }
}
