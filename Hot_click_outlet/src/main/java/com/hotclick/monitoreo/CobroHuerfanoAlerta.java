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
 * <p>Criterio de la marca propia. Solo se alerta fuerte si la metadata del intent trae una marca que ponemos nosotros al
 * crear el cobro y que se puede verificar por su forma: {@code pedidoId} (checkout con tarjeta) o {@code pagoId} (SINPE del
 * marketplace) como números positivos, o {@code origen=marketplace-sinpe}. Un intent {@code succeeded} sin ninguna marca
 * nuestra puede ser una suscripción o renovación de plan, o un checkout alojado cuya metadata ONVO no copia al intent: no
 * se puede decir que sea un cobro nuestro sin registro, así que solo se anota (WARN y contador aparte, sin Sentry).
 *
 * <p>Alerta fuerte: {@code [ALERTA-PAGO]} con log ERROR y {@code Sentry.captureMessage} (el mismo par que usa INF-03 en
 * {@link OnvoPedidosPendientesJob}) y el contador {@value #METRICA}. El id del intent va enmascarado; el mensaje solo lleva
 * monto, moneda, modo, marcas de origen y fecha; nunca datos del comprador ni secretos.
 *
 * <p>Dedupe: por separado para cada camino, se recuerdan en memoria los últimos {@value #MAX_RECORDADOS} intents durante
 * {@link #VIGENCIA}; un reintento de ONVO del mismo intent no repite el aviso ni suma al contador (los contadores cuentan
 * intents distintos, no entregas). Es por instancia: un reinicio, o una segunda instancia, puede repetir el aviso UNA vez.
 *
 * <p>Nunca lanza: el aviso es de mejor esfuerzo y no puede cambiar la respuesta del webhook.
 */
@Component
public class CobroHuerfanoAlerta {

    private static final Logger log = LoggerFactory.getLogger(CobroHuerfanoAlerta.class);

    /** Intents huérfanos con marca propia (una alerta fuerte por cada uno). */
    public static final String METRICA = "hotclick.onvo.webhook.intent_huerfano";
    /** Intents succeeded sin Pago y sin marca propia (solo se anotan, sin alerta fuerte). */
    public static final String METRICA_SIN_MARCA = "hotclick.onvo.webhook.intent_sin_marca";

    static final int MAX_RECORDADOS = 500;
    static final Duration VIGENCIA = Duration.ofHours(24);

    /**
     * Flujos propios cuyo cobro se resuelve por la sesión de checkout ({@code checkout-session.succeeded}) y nunca deja un
     * {@code Pago} atado al intent: no son huérfanos. Espejo de {@code EnlacePagoOnvoService.TIPO_METADATA},
     * {@code CobroQrRepartidorService.TIPO_METADATA} y {@code PosTarjetaOnvoService.ORIGEN_POS_QR} (los cubre una prueba).
     */
    static final Set<String> TIPOS_OTRO_FLUJO = Set.of("ENLACE_FACTURA_TARDIA", "COBRO_QR_REPARTIDOR");
    static final String ORIGEN_POS_QR = "pos-qr";
    /** Espejo del literal que pone {@code SinpeOnvoMarketplaceService#iniciar} en metadata.origen del intent SINPE. */
    static final String ORIGEN_SINPE_MARKETPLACE = "marketplace-sinpe";

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_.\\-]{1,40}");
    private static final Pattern MONEDA = Pattern.compile("[A-Za-z]{3}");
    private static final Pattern MONTO = Pattern.compile("\\d{1,12}(\\.\\d{1,2})?");
    private static final Pattern FECHA = Pattern.compile("[0-9T:.+\\-Z ]{1,40}");

    private final Counter huerfanos;
    private final Counter sinMarca;
    private final Clock clock;
    /** Destino del aviso a Sentry; se inyecta en pruebas (el mock estático de Sentry no está disponible en este proyecto). */
    private final java.util.function.Consumer<String> sentry;

    private final Vistos conMarca = new Vistos();
    private final Vistos sinMarcaVistos = new Vistos();

    @Autowired
    public CobroHuerfanoAlerta(MeterRegistry registry) {
        this(registry, Clock.systemUTC());
    }

    CobroHuerfanoAlerta(MeterRegistry registry, Clock clock) {
        this(registry, clock, texto -> Sentry.captureMessage(texto, SentryLevel.ERROR));
    }

    CobroHuerfanoAlerta(MeterRegistry registry, Clock clock, java.util.function.Consumer<String> sentry) {
        this.sentry = sentry;
        this.huerfanos = Counter.builder(METRICA)
            .description("payment-intent.succeeded de ONVO sin Pago nuestro y con marca propia (cobro sin registro), por intent distinto")
            .register(registry);
        this.sinMarca = Counter.builder(METRICA_SIN_MARCA)
            .description("payment-intent.succeeded de ONVO sin Pago y sin marca propia (suscripción o checkout alojado sin metadata), por intent distinto")
            .register(registry);
        this.clock = clock;
    }

    /**
     * Registra un intent cobrado (confirmado por GET a ONVO) que no tiene {@code Pago}. Devuelve true solo si en esta
     * llamada se emitió la alerta fuerte (intent con marca propia, primera vez en la ventana y no es de otro flujo propio).
     * Sin marca propia solo se anota con WARN y el contador {@value #METRICA_SIN_MARCA} y devuelve false.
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
            boolean marcaPropia = tieneMarcaPropia(metadata);
            if (!(marcaPropia ? conMarca : sinMarcaVistos).nuevo(intentId, ahora)) {
                log.debug("[onvo] Cobro sin registro ya avisado: {}", OnvoService.enmascarar(intentId));
                return false;
            }
            if (!marcaPropia) {
                sinMarca.increment();
                log.warn("[onvo] Intent sin marca propia y sin Pago: no se puede atribuir a un cobro nuestro (puede ser una "
                    + "suscripción o un checkout alojado sin metadata). {}", detalle(intentId, intent, metadata));
                return false;
            }
            huerfanos.increment();
            String texto = "Cobro ONVO sin registro: llegó payment-intent.succeeded de un intent con marca propia que no "
                + "corresponde a ningún pago nuestro. " + detalle(intentId, intent, metadata)
                + ". Qué hacer: si el cobro es de hace pocos minutos, esperar y revisar si el pedido aparece; si no aparece,"
                + " ubicar el cobro en el panel de ONVO y decidir con el dueño si se reembolsa o se registra a mano.";
            log.error("[ALERTA-PAGO] {}", texto);
            avisarSentry("[ALERTA-PAGO] " + texto);
            return true;
        } catch (RuntimeException e) {
            log.warn("[onvo] No se pudo registrar el cobro sin registro ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    /** Intents con marca propia recordados ahora (para pruebas del tope de memoria). */
    synchronized int recordadosAhora() {
        return conMarca.size();
    }

    /** Intents sin marca propia recordados ahora (para pruebas del tope de memoria). */
    synchronized int recordadosSinMarcaAhora() {
        return sinMarcaVistos.size();
    }

    /** Intent (completo, solo en memoria) → instante del primer aviso. Orden de inserción = más viejo primero. */
    private static final class Vistos {
        private final Map<String, Long> mapa = new LinkedHashMap<>(64, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                return size() > MAX_RECORDADOS;
            }
        };

        /** true si es la primera vez en la ventana (y lo recuerda). */
        boolean nuevo(String intentId, long ahora) {
            long corte = ahora - VIGENCIA.toMillis();
            for (Iterator<Long> it = mapa.values().iterator(); it.hasNext(); ) {
                if (it.next() > corte) break;
                it.remove();
            }
            if (mapa.containsKey(intentId)) return false;
            mapa.put(intentId, ahora);
            return true;
        }

        int size() {
            return mapa.size();
        }
    }

    private String detalle(String intentId, Map<?, ?> intent, Map<?, ?> metadata) {
        return "intent=" + OnvoService.enmascarar(intentId)
            + " montoCentimos=" + monto(valor(intent, "amount"))
            + " moneda=" + moneda(valor(intent, "currency"))
            + " modo=" + token(valor(intent, "mode"))
            + " origen=" + token(valor(metadata, "origen"))
            + " tipo=" + token(valor(metadata, "tipo"))
            + " pedidoId=" + idInterno(valor(metadata, "pedidoId"))
            + " pagoId=" + idInterno(valor(metadata, "pagoId"))
            + " recibido=" + Instant.now(clock)
            + " creadoEnOnvo=" + fecha(valor(intent, "createdAt"));
    }

    private void avisarSentry(String texto) {
        try {
            // Por defecto Sentry.captureMessage: no-op si Sentry no está inicializado (sin SENTRY_DSN).
            sentry.accept(texto);
        } catch (RuntimeException e) {
            log.warn("[onvo] Sentry no recibió el aviso de cobro sin registro ({})", e.getClass().getSimpleName());
        }
    }

    private static boolean esDeOtroFlujo(Map<?, ?> metadata) {
        String origen = valor(metadata, "origen");
        String tipo = valor(metadata, "tipo");
        return ORIGEN_POS_QR.equals(origen) || (tipo != null && TIPOS_OTRO_FLUJO.contains(tipo));
    }

    /** Marca nuestra verificable por su forma: pedidoId o pagoId positivos, u origen del SINPE del marketplace. */
    private static boolean tieneMarcaPropia(Map<?, ?> metadata) {
        return !"?".equals(idInterno(valor(metadata, "pedidoId")))
            || !"?".equals(idInterno(valor(metadata, "pagoId")))
            || ORIGEN_SINPE_MARKETPLACE.equals(valor(metadata, "origen"));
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
