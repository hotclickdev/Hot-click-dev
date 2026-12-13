package com.hotclick.service;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import jakarta.annotation.PostConstruct;
import com.hotclick.service.onvo.OnvoApiBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cliente HTTP para la API de ONVO Pay (pasarela de tarjetas costarricense).
 * Sin onvo.secret-key, solo los perfiles dev y test simulan ONVO con datos ficticios.
 * En cualquier otro perfil queda cerrado: ninguna operación crea cobros ni los da por pagados.
 */
@Service
public class OnvoService {

    private static final Logger log = LoggerFactory.getLogger(OnvoService.class);
    /** API oficial salvo en una simulación local explícita (ver {@link OnvoApiBase}); se fija en {@link #init()}. */
    private String apiBase = OnvoApiBase.PRODUCCION;
    private static final Pattern ID_ONVO = Pattern.compile("[A-Za-z0-9_-]{1,100}");
    private static final String PREFIJO_LLAVE_PRUEBA = "onvo_test_";

    @Value("${onvo.secret-key:}")
    private String secretKey;

    @Value("${onvo.webhook-secret:}")
    private String webhookSecret;

    @Value("${onvo.api-base:}")
    private String apiBaseConfigurada;

    /** Opt-in explícito (PAYMENTS_ONVO_PERMITIR_LLAVE_TEST): acepta llave onvo_test_ fuera de dev/test. Nunca activa el mock. */
    @Value("${payments.onvo.permitir-llave-test:false}")
    private boolean permitirLlaveTest = false;

    @Value("${onvo.publishable-key:}")
    private String publishableKey;

    /** Número destino SINPE Móvil que asigna ONVO (ONVO_SINPE_DESTINO). Sin valor por defecto: vacío = SINPE manual no disponible. */
    @Value("${onvo.sinpe-destino:}")
    private String sinpeDestino;

    private static final Pattern TELEFONO_SINPE = Pattern.compile("\\+?[0-9]{8,15}");

    private final RestTemplate restTemplate;

    @Autowired(required = false)
    private Environment environment;

    private boolean mockMode = false;
    private boolean pagosDisponibles = false;

    public OnvoService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @PostConstruct
    public void init() {
        apiBase = OnvoApiBase.resolver(apiBaseConfigurada, environment);
        boolean credenciales = secretKey != null && !secretKey.isBlank();
        boolean simulacion = perfilDeSimulacion();
        mockMode = !credenciales && simulacion;
        pagosDisponibles = credenciales || mockMode;
        if (mockMode) {
            log.warn("[onvo] Sin ONVO_SECRET_KEY en perfil dev/test — modo simulado. No cobra tarjetas reales.");
            return;
        }
        if (!credenciales) {
            log.error("[ALERTA-PAGO] ONVO sin ONVO_SECRET_KEY fuera de dev/test. Pagos con tarjeta deshabilitados.");
            return;
        }
        if (esLlaveDePrueba() && !simulacion && permitirLlaveTest) {
            log.warn("[ALERTA-PAGO] ONVO en MODO PRUEBA en perfil no-dev por opt-in (payments.onvo.permitir-llave-test). No se cobra plata real.");
            avisarSiFaltaSinpeDestino();
            return;
        }
        if (esLlaveDePrueba() && !simulacion) {
            // Con una llave de prueba, una tarjeta de prueba pública daría el pedido por pagado sin plata real.
            pagosDisponibles = false;
            log.error("[ALERTA-PAGO] ONVO con llave de prueba fuera de dev/test. Pagos con tarjeta deshabilitados.");
            return;
        }
        avisarSiFaltaSinpeDestino();
        log.info("[onvo] Cliente inicializado (live={})", !esLlaveDePrueba());
    }

    /** P-04: sin ONVO_SINPE_DESTINO válido, SINPE queda desactivado (sinpeDestino()==""), nunca otro número. */
    boolean avisarSiFaltaSinpeDestino() {
        if (!sinpeDestino().isEmpty()) return false;
        log.error("[ALERTA-PAGO] ONVO_SINPE_DESTINO falta o no es un teléfono válido: SINPE Móvil desactivado.");
        return true;
    }

    private boolean esLlaveDePrueba() {
        return secretKey != null && secretKey.startsWith(PREFIJO_LLAVE_PRUEBA);
    }

    /** Modo («test» o «live») que tienen que traer la sesión y el intent de ONVO según la llave configurada. */
    public String modoEsperado() {
        return esLlaveDePrueba() ? "test" : "live";
    }

    @Value("${hotclick.sim.cobros-prueba-liquidables:false}")
    private boolean simCobrosPruebaLiquidables;

    /**
     * Solo simulación local: con la propiedad {@code hotclick.sim.cobros-prueba-liquidables=true} los cobros hechos
     * con llave de prueba NO se marcan es_prueba, para poder ejercer liquidaciones en {@code hotclick_sim}.
     * Candado: perfil sim con dev/test, nunca prod/production/staging, y solo con llave de prueba (nunca con live).
     * En cualquier otro caso devuelve false y rige P-04 sin cambios.
     */
    public boolean cobrosDePruebaLiquidables() {
        return simCobrosPruebaLiquidables
            && environment != null
            && esLlaveDePrueba()
            && !perfilProduccionActivo()
            && environment.acceptsProfiles(Profiles.of("sim & (dev | test) & !prod & !production & !staging"));
    }

    private boolean perfilDeSimulacion() {
        return environment != null
            && !perfilProduccionActivo()
            && environment.acceptsProfiles(Profiles.of("(dev | test) & !prod & !production"));
    }

    /** prod/production activos en cualquier capitalización (PROD, Production…): nunca se simula. */
    private boolean perfilProduccionActivo() {
        for (String p : environment.getActiveProfiles()) {
            String n = p == null ? "" : p.trim().toLowerCase(Locale.ROOT);
            if (n.equals("prod") || n.equals("production")) return true;
        }
        return false;
    }

    /** Sin llave fuera de dev/test: falla antes de tocar ONVO o de inventar un id. */
    private void exigirPagosDisponibles() {
        if (!pagosDisponibles) {
            throw new IllegalStateException("ONVO no está configurado. No se procesó el pago.");
        }
    }

    public boolean isPagosDisponibles() { return pagosDisponibles; }

    /**
     * Fail-closed para canales nuevos (bot de Telegram del comprador): solo cobra con el modo SIMULADO de dev/test
     * o con una llave {@code onvo_test_}. Llave live, llave vacía o pagos no disponibles = false (no se cobra).
     */
    public boolean esSandbox() {
        if (!pagosDisponibles) return false;
        return mockMode || esLlaveDePrueba();
    }

    /**
     * Destino SINPE Móvil de ONVO desde la configuración (la API de ONVO no lo devuelve). Fail-closed: vacío
     * si falta o no tiene forma de teléfono; quien lo use debe tratar el vacío como «SINPE no disponible».
     */
    public String sinpeDestino() {
        if (sinpeDestino == null) return "";
        String limpio = sinpeDestino.replaceAll("[\\s-]", "");
        return TELEFONO_SINPE.matcher(limpio).matches() ? limpio : "";
    }

    /** Solo para tests. */
    void setSinpeDestinoParaTest(String valor) { this.sinpeDestino = valor; }

    /**
     * SINPERefNumber (25 caracteres) de la transferencia SINPE ligada al payment intent, leído de
     * GET /v1/mobile-transfers/list (la API no filtra por intent: se filtra aquí). null si no hay, si no hay
     * llave o si la cuenta no tiene habilitada la consulta (ONVO responde 400 sin número personalizado).
     * Nunca lanza: es un dato informativo que no decide ningún cobro.
     */
    public String sinpeRefNumberDe(String intentId) {
        if (!consultable(intentId)) return null;
        try {
            Map<?, ?> body = getOnvo("/mobile-transfers/list?status=received&limit=100");
            return sinpeRefDeLista(body, intentId);
        } catch (RuntimeException e) {
            log.debug("[onvo] SINPERefNumber no disponible para intent {}: {}", intentId, e.getClass().getSimpleName());
            return null;
        }
    }

    static String sinpeRefDeLista(Map<?, ?> body, String intentId) {
        if (body == null || !(body.get("data") instanceof java.util.List<?> lista)) return null;
        for (Object o : lista) {
            if (o instanceof Map<?, ?> t && intentId.equals(String.valueOf(t.get("paymentIntentId")))) {
                Object ref = t.get("SINPERefNumber");
                String r = ref == null ? "" : String.valueOf(ref).trim();
                return r.isEmpty() || r.length() > 25 ? null : r;
            }
        }
        return null;
    }

    public String getWebhookSecret() { return webhookSecret; }

    public String getPublishableKey() { return publishableKey != null ? publishableKey : ""; }

    public boolean isMockMode() { return mockMode; }

    /** Resultado de crear una sesión de checkout hospedado en ONVO. */
    public record OnvoCheckoutSession(String id, String url) {}

    /** Payment intent para el SDK embebido (Apple Pay, Google Pay, tarjeta). */
    public record OnvoPaymentIntent(String id) {}

    /** Método de pago SINPE Móvil en ONVO. */
    public record OnvoPaymentMethod(String id) {}

    /**
     * Crea una sesión de checkout hospedado en modo pago único (one-time-link).
     * Los montos se envían en la unidad menor de la moneda (colones × 100).
     */
    /**
     * Igual que {@link #crearCheckoutSession(int, String, String, String, String, Map)} pero a nombre
     * de una cuenta conectada (campo {@code onBehalfOf} de CreateOneTimeLink). Quien llama solo pasa
     * el id si la cuenta está ACTIVA. No toca split pay ni comisiones.
     */
    @CircuitBreaker(name = "onvo", fallbackMethod = "crearCheckoutSessionOnBehalfFallback")
    @Retry(name = "onvo")
    public OnvoCheckoutSession crearCheckoutSession(int totalColones, String descripcion,
                                                    String successUrl, String cancelUrl,
                                                    String customerEmail, Map<String, String> metadata,
                                                    String onBehalfOf) {
        if (mockMode) {
            return new OnvoCheckoutSession("onvo_mock_" + System.currentTimeMillis(), successUrl);
        }
        exigirPagosDisponibles();
        Map<String, Object> lineItem = Map.of(
            "quantity", 1,
            "unitAmount", totalColones * 100L,
            "currency", "CRC",
            "description", descripcion
        );
        Map<String, Object> body = new HashMap<>();
        body.put("lineItems", List.of(lineItem));
        body.put("redirectUrl", successUrl);
        body.put("cancelUrl", cancelUrl);
        body.put("metadata", metadata);
        if (customerEmail != null && !customerEmail.isBlank()) {
            body.put("customerEmail", customerEmail);
        }
        if (onBehalfOf != null && ID_ONVO.matcher(onBehalfOf).matches()) {
            body.put("onBehalfOf", onBehalfOf);
        }
        try {
            return parseCheckout(postOnvo("/checkout/sessions/one-time-link", body));
        } catch (HttpClientErrorException e) {
            throw new IllegalStateException(OnvoErrorSupport.mensajeCliente(e));
        }
    }

    @SuppressWarnings("unused")
    private OnvoCheckoutSession crearCheckoutSessionOnBehalfFallback(int totalColones, String descripcion,
                                                                     String successUrl, String cancelUrl,
                                                                     String customerEmail, Map<String, String> metadata,
                                                                     String onBehalfOf, Throwable t) {
        throw relanzarFalloOnvo("crearCheckoutSession", t);
    }

    @CircuitBreaker(name = "onvo", fallbackMethod = "crearCheckoutSessionFallback")
    @Retry(name = "onvo")
    public OnvoCheckoutSession crearCheckoutSession(int totalColones, String descripcion,
                                                    String successUrl, String cancelUrl,
                                                    String customerEmail, Map<String, String> metadata) {
        if (mockMode) {
            return new OnvoCheckoutSession("onvo_mock_" + System.currentTimeMillis(), successUrl);
        }
        exigirPagosDisponibles();

        Map<String, Object> lineItem = Map.of(
            "quantity", 1,
            "unitAmount", totalColones * 100L,
            "currency", "CRC",
            "description", descripcion
        );

        Map<String, Object> body = new HashMap<>();
        body.put("lineItems", List.of(lineItem));
        body.put("redirectUrl", successUrl);
        body.put("cancelUrl", cancelUrl);
        body.put("metadata", metadata);
        if (customerEmail != null && !customerEmail.isBlank()) {
            body.put("customerEmail", customerEmail);
        }

        try {
            return parseCheckout(postOnvo("/checkout/sessions/one-time-link", body));
        } catch (HttpClientErrorException e) {
            throw new IllegalStateException(OnvoErrorSupport.mensajeCliente(e));
        }
    }

    /**
     * Crea un payment intent para cobro embebido con el Web SDK de ONVO.
     * Monto en unidad menor (colones × 100).
     */
    @CircuitBreaker(name = "onvo", fallbackMethod = "crearPaymentIntentFallback")
    @Retry(name = "onvo")
    public OnvoPaymentIntent crearPaymentIntent(int totalColones, String descripcion,
                                                Map<String, String> metadata) {
        if (mockMode) {
            return new OnvoPaymentIntent("onvo_pi_mock_" + System.currentTimeMillis());
        }
        exigirPagosDisponibles();

        Map<String, Object> body = new HashMap<>();
        body.put("amount", totalColones * 100L);
        body.put("currency", "CRC");
        body.put("description", descripcion);
        if (metadata != null && !metadata.isEmpty()) {
            body.put("metadata", metadata);
        }

        try {
            return parsePaymentIntent(postOnvo("/payment-intents", body));
        } catch (HttpClientErrorException e) {
            throw new IllegalStateException(OnvoErrorSupport.mensajeCliente(e));
        }
    }

    /**
     * Crea un payment method tipo mobile_number (SINPE Móvil).
     */
    @CircuitBreaker(name = "onvo", fallbackMethod = "crearMetodoPagoSinpeFallback")
    @Retry(name = "onvo")
    public OnvoPaymentMethod crearMetodoPagoSinpe(String identificacion, String numeroE164,
                                                  String nombre, String email) {
        if (mockMode) {
            return new OnvoPaymentMethod("onvo_pm_mock_" + System.currentTimeMillis());
        }
        exigirPagosDisponibles();
        Map<String, Object> body = cuerpoMetodoSinpe(identificacion, numeroE164, nombre, email);
        try {
            return parsePaymentMethod(postOnvo("/payment-methods", body));
        } catch (HttpClientErrorException e) {
            throw new IllegalStateException(OnvoErrorSupport.mensajeCliente(e));
        }
    }

    @CircuitBreaker(name = "onvo", fallbackMethod = "confirmarPaymentIntentFallback")
    @Retry(name = "onvo")
    public void confirmarPaymentIntent(String intentId, String paymentMethodId) {
        if (mockMode) return;
        exigirPagosDisponibles();
        try {
            postOnvo("/payment-intents/" + intentId + "/confirm",
                Map.of("paymentMethodId", paymentMethodId));
        } catch (HttpClientErrorException e) {
            throw new IllegalStateException(OnvoErrorSupport.mensajeCliente(e));
        }
    }

    /**
     * Enum identificationType de ONVO para mobile_number: 0 física nacional, 1 residente, 2 estatal,
     * 3 jurídica, 4 autónoma, 5 diplomático, 9 extranjero. Distinto del enum 1-4 de bankDeposit.
     */
    private static final Map<Integer, Pattern> IDENTIFICACION_POR_TIPO = Map.of(
        0, Pattern.compile("0\\d-\\d{4}-\\d{4}"),
        1, Pattern.compile("1\\d{11}"),
        2, Pattern.compile("2-\\d{3}-\\d{6}"),
        3, Pattern.compile("3-\\d{3}-\\d{6}"),
        4, Pattern.compile("4-000-\\d{6}"),
        5, Pattern.compile("5\\d{11}"),
        9, Pattern.compile("9\\d{11}"));

    public static boolean tipoIdentificacionValido(Integer tipo) {
        return tipo != null && IDENTIFICACION_POR_TIPO.containsKey(tipo);
    }

    /** Formato exacto de mobileNumber.identification según el tipo (guía SINPE Móvil de ONVO). */
    public static boolean identificacionSinpeValida(String identificacion, Integer tipo) {
        if (identificacion == null || !tipoIdentificacionValido(tipo)) return false;
        String v = identificacion.trim();
        return v.length() <= 20 && IDENTIFICACION_POR_TIPO.get(tipo).matcher(v).matches();
    }

    private static final String PREFIJO_CR = "+506";
    private static final Pattern OCHO_DIGITOS = Pattern.compile("\\d{8}");

    /**
     * Normaliza el SINPE del comprador a E.164 (+506 y 8 dígitos, 12 caracteres): quita espacios y guiones
     * y antepone +506 si falta. Devuelve null si no queda en 8 dígitos (fail-closed).
     */
    public static String normalizarNumeroSinpe(String telefono) {
        if (telefono == null) return null;
        String v = telefono.replaceAll("[\\s-]", "");
        if (v.length() > 20) return null;
        if (v.startsWith(PREFIJO_CR)) v = v.substring(PREFIJO_CR.length());
        else if (v.length() == 11 && v.startsWith("506")) v = v.substring(3);
        return OCHO_DIGITOS.matcher(v).matches() ? PREFIJO_CR + v : null;
    }

    /**
     * Método mobile_number para SINPE por ONVO (POS y marketplace): identificación, tipo y número SINPE del
     * COMPRADOR (no el destino). Valida todo antes de llamar a ONVO.
     */
    @CircuitBreaker(name = "onvo", fallbackMethod = "crearMetodoPagoSinpePosFallback")
    public OnvoPaymentMethod crearMetodoPagoSinpePos(String identificacion, int tipoIdentificacion,
                                                     String telefonoComprador, String nombre) {
        if (!identificacionSinpeValida(identificacion, tipoIdentificacion)) {
            throw new IllegalArgumentException("Identificación inválida para SINPE Móvil");
        }
        String numero = normalizarNumeroSinpe(telefonoComprador);
        if (numero == null) {
            throw new IllegalArgumentException("Número SINPE Móvil del comprador inválido");
        }
        if (mockMode) {
            return new OnvoPaymentMethod("onvo_pm_mock_" + System.currentTimeMillis());
        }
        exigirPagosDisponibles();
        Map<String, Object> mobile = new HashMap<>();
        mobile.put("identification", identificacion.trim());
        mobile.put("identificationType", tipoIdentificacion);
        mobile.put("number", numero);
        Map<String, Object> billing = new HashMap<>();
        billing.put("name", nombre == null || nombre.isBlank() ? "Cliente" : nombre.trim());
        Map<String, Object> body = new HashMap<>();
        body.put("type", "mobile_number");
        body.put("mobileNumber", mobile);
        body.put("billing", billing);
        try {
            return parsePaymentMethod(postOnvo("/payment-methods", body));
        } catch (HttpClientErrorException e) {
            throw new IllegalStateException(OnvoErrorSupport.mensajeCliente(e));
        }
    }

    /**
     * Cancela el payment intent (POST /v1/payment-intents/{id}/cancel). Un intent SINPE no vence solo en ONVO:
     * el POS lo cancela al cumplirse su propio timeout. Devuelve el status que responde ONVO
     * ("" si no se pudo: sin llave, id inválido o error); quien llama solo da por cancelado con "canceled".
     */
    public String cancelarPaymentIntent(String intentId) {
        if (!consultable(intentId)) return "";
        try {
            Map<?, ?> body = postOnvo("/payment-intents/" + intentId + "/cancel", Map.of());
            return body == null || body.get("status") == null ? "" : String.valueOf(body.get("status"));
        } catch (RuntimeException e) {
            log.warn("[onvo] No se pudo cancelar el payment intent {}: {}", intentId, e.getMessage());
            return "";
        }
    }

    static Map<String, Object> cuerpoMetodoSinpe(String identificacion, String numeroE164,
                                                 String nombre, String email) {
        Map<String, Object> mobile = new HashMap<>();
        mobile.put("identification", identificacion);
        mobile.put("identificationType", 0);
        mobile.put("number", numeroE164);
        Map<String, Object> billing = new HashMap<>();
        billing.put("name", nombre);
        if (email != null && !email.isBlank()) {
            billing.put("email", email);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("type", "mobile_number");
        body.put("mobileNumber", mobile);
        body.put("billing", billing);
        return body;
    }

    public boolean paymentIntentPagado(String intentId) {
        return "succeeded".equalsIgnoreCase(paymentIntentStatus(intentId));
    }

    @CircuitBreaker(name = "onvo", fallbackMethod = "paymentIntentStatusFallback")
    @Retry(name = "onvo")
    public String paymentIntentStatus(String intentId) {
        if (!consultable(intentId)) return "";
        try {
            Map<?, ?> body = getOnvo("/payment-intents/" + intentId);
            String status = body == null || body.get("status") == null
                ? "" : String.valueOf(body.get("status"));
            return status;
        } catch (HttpClientErrorException e) {
            log.warn("[onvo] No se pudo leer payment intent {}: {}", intentId, e.getStatusCode());
            return "";
        }
    }

    /**
     * Lee la checkout session en ONVO (GET /v1/checkout/sessions/{id}). La confirmación de un pedido
     * usa esta respuesta, nunca el cuerpo del webhook. Vacío si ONVO no la tiene o no hay llave.
     */
    @CircuitBreaker(name = "onvo", fallbackMethod = "lecturaFallback")
    @Retry(name = "onvo")
    public Map<?, ?> obtenerCheckoutSession(String sessionId) {
        return leer("/checkout/sessions/", sessionId);
    }

    /** Lee el payment intent en ONVO (GET /v1/payment-intents/{id}): estado, monto en céntimos y moneda. */
    @CircuitBreaker(name = "onvo", fallbackMethod = "lecturaFallback")
    @Retry(name = "onvo")
    public Map<?, ?> obtenerPaymentIntent(String intentId) {
        return leer("/payment-intents/", intentId);
    }

    /**
     * Solo un 404 significa «ONVO no la tiene» y da vacío. 401/403/429 (llave revocada o mal rotada,
     * límite de tasa) y 5xx o red se relanzan: no se sabe si hubo cobro, así que nadie cancela por eso.
     */
    private Map<?, ?> leer(String ruta, String id) {
        if (!consultable(id)) return Map.of();
        try {
            Map<?, ?> body = getOnvo(ruta + id);
            return body == null ? Map.of() : body;
        } catch (HttpClientErrorException.NotFound e) {
            log.warn("[onvo] ONVO no tiene {}{}", ruta, enmascarar(id));
            return Map.of();
        }
    }

    /**
     * Expira la checkout session en ONVO (POST /v1/checkout/sessions/{id}/expire) para que ya no se pueda
     * pagar. Devuelve la sesión que responde ONVO; vacío si ONVO no la tiene (404) o no hay llave.
     * Cualquier otro error se relanza: sin confirmar que expiró no se cancela el pedido.
     */
    @CircuitBreaker(name = "onvo", fallbackMethod = "lecturaFallback")
    public Map<?, ?> expirarCheckoutSession(String sessionId) {
        ResultadoExpirar r = expirarCheckoutSessionTipado(sessionId);
        return r.tipo() == TipoExpirar.RESPUESTA ? r.sesion() : Map.of();
    }

    /** BAJO QA7-B1 (a): cómo terminó el expire. Solo {@code NO_EXISTE} es un 404 explícito de ONVO. */
    public enum TipoExpirar { RESPUESTA, NO_EXISTE, SIN_CUERPO, NO_CONSULTABLE }

    public record ResultadoExpirar(TipoExpirar tipo, Map<?, ?> sesion) {}

    /**
     * Igual que {@link #expirarCheckoutSession} pero sin mezclar los casos: un 2xx con cuerpo, un 404 explícito,
     * un 2xx sin cuerpo o un id que no se consulta (mock, sin llave o sin forma de ONVO). Los demás errores se relanzan.
     */
    public ResultadoExpirar expirarCheckoutSessionTipado(String sessionId) {
        if (!consultable(sessionId)) return new ResultadoExpirar(TipoExpirar.NO_CONSULTABLE, Map.of());
        try {
            Map<?, ?> body = postOnvo("/checkout/sessions/" + sessionId + "/expire", Map.of());
            return body == null || body.isEmpty()
                ? new ResultadoExpirar(TipoExpirar.SIN_CUERPO, Map.of())
                : new ResultadoExpirar(TipoExpirar.RESPUESTA, body);
        } catch (HttpClientErrorException.NotFound e) {
            log.warn("[onvo] ONVO no tiene la sesión {} para expirar", enmascarar(sessionId));
            return new ResultadoExpirar(TipoExpirar.NO_EXISTE, Map.of());
        }
    }

    /** Refund de ONVO: id y status (pending, succeeded o failed). */
    public record OnvoReembolso(String id, String status) {}

    /** OpenAPI Refund.reason: si no se indica, ONVO usa este mismo valor. */
    static final String REASON_REEMBOLSO_CLIENTE = "requested_by_customer";

    /** true si se puede pedir o leer un reembolso de este payment intent (no mock, con llave, id con forma de ONVO). */
    public boolean reembolsable(String intentId) {
        return consultable(intentId);
    }

    /**
     * Reembolso de un payment intent ya capturado ({@code POST /v1/refunds}).
     * Contrato: <a href="https://docs.onvopay.com/payments/refunds">guía</a> y esquema {@code Refund} de
     * openapi.yaml: {@code paymentIntentId}, {@code amount} en la unidad menor (céntimos si es CRC),
     * {@code description} y {@code reason}. {@code currency} es readOnly: no se manda.
     * <p>QA (ONVO TEST): este POST, con {@code paymentIntentId} y {@code amount}
     * en céntimos, igual respondió 400 {@code refunds.payment_intent_already_payed} con el intent
     * {@code succeeded} y {@code receivedAmount} igual al total. El código no está en el OpenAPI.
     * No hay campo {@code chargeId} de entrada ni otro endpoint de refund. Cancelar el intent no devuelve el cobro.
     * Sin @Retry ni fallback: un reintento podría devolver dos veces. Los errores se relanzan.
     * La clave de idempotencia no se manda: ONVO no la documenta y un POST con ese header dio 400.
     */
    @SuppressWarnings("java:S1172") // idempotencyKey: registro local; el header no está en el contrato de ONVO
    public OnvoReembolso crearReembolso(String intentId, String descripcion, String idempotencyKey, long amountCentimos) {
        if (!consultable(intentId)) throw new IllegalStateException("ONVO no disponible para reembolsar");
        if (amountCentimos <= 0) throw new IllegalArgumentException("El reembolso exige el monto en céntimos");
        Map<String, Object> body = new HashMap<>();
        body.put("paymentIntentId", intentId);
        body.put("amount", amountCentimos);
        body.put("reason", REASON_REEMBOLSO_CLIENTE);
        if (descripcion != null) body.put("description", descripcion);
        OnvoReembolso r;
        try {
            r = parseReembolso(postOnvo("/refunds", body));
        } catch (HttpClientErrorException e) {
            log.warn("[onvo] ONVO rechazó el reembolso del intent {}: {} {}", enmascarar(intentId),
                e.getStatusCode(), motivoOnvo(e.getResponseBodyAsString()));
            throw e;
        }
        log.info("[onvo] Reembolso {} del intent {}: {}", enmascarar(r.id()), enmascarar(intentId), r.status());
        return r;
    }

    /** Lee un refund (GET /v1/refunds/{id}). Los errores se relanzan. */
    public OnvoReembolso obtenerReembolso(String refundId) {
        if (!consultable(refundId)) throw new IllegalStateException("ONVO no disponible para leer el reembolso");
        return parseReembolso(getOnvo("/refunds/" + refundId));
    }

    private static OnvoReembolso parseReembolso(Map<?, ?> body) {
        if (body == null || body.get("id") == null || body.get("status") == null) {
            throw new IllegalStateException("Respuesta inválida de ONVO al reembolsar");
        }
        return new OnvoReembolso(String.valueOf(body.get("id")), String.valueOf(body.get("status")));
    }

    /** Mock o sin llave no consultan; el id viaja en la URL y solo se aceptan ids con forma de ONVO. */
    private boolean consultable(String id) {
        return !mockMode && pagosDisponibles && id != null && ID_ONVO.matcher(id).matches();
    }

    @SuppressWarnings("rawtypes")
    private Map<?, ?> getOnvo(String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(secretKey);
        ResponseEntity<Map> resp = restTemplate.exchange(
            apiBase + path, HttpMethod.GET, new HttpEntity<>(headers), Map.class);
        return resp.getBody();
    }

    @SuppressWarnings("rawtypes")
    private Map<?, ?> postOnvo(String path, Map<String, Object> body) {
        return postOnvo(path, body, null);
    }

    @SuppressWarnings("rawtypes")
    private Map<?, ?> postOnvo(String path, Map<String, Object> body, HttpHeaders extra) {
        HttpHeaders headers = new HttpHeaders();
        if (extra != null) headers.addAll(extra);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(secretKey);
        ResponseEntity<Map> resp = restTemplate.exchange(
            apiBase + path, HttpMethod.POST, new HttpEntity<>(body, headers), Map.class);
        return resp.getBody();
    }

    private OnvoCheckoutSession parseCheckout(Map<?, ?> respBody) {
        if (respBody == null || respBody.get("id") == null || respBody.get("url") == null) {
            throw new IllegalStateException("Respuesta inválida de ONVO al crear checkout session");
        }
        String id = String.valueOf(respBody.get("id"));
        log.info("[onvo] Checkout session creada: {}", enmascarar(id));
        return new OnvoCheckoutSession(id, String.valueOf(respBody.get("url")));
    }

    private OnvoPaymentIntent parsePaymentIntent(Map<?, ?> respBody) {
        if (respBody == null || respBody.get("id") == null) {
            throw new IllegalStateException("Respuesta inválida de ONVO al crear payment intent");
        }
        String id = String.valueOf(respBody.get("id"));
        log.info("[onvo] Payment intent creado: {}", enmascarar(id));
        return new OnvoPaymentIntent(id);
    }

    private OnvoPaymentMethod parsePaymentMethod(Map<?, ?> respBody) {
        if (respBody == null || respBody.get("id") == null) {
            throw new IllegalStateException("Respuesta inválida de ONVO al crear método SINPE");
        }
        return new OnvoPaymentMethod(String.valueOf(respBody.get("id")));
    }

    private OnvoPaymentMethod crearMetodoPagoSinpePosFallback(String identificacion, int tipo, String telefono, String nombre, Throwable t) {
        throw relanzarFalloOnvo("crearMetodoPagoSinpePos", t);
    }

    /** Solo cuando el circuito está OPEN. Cualquier otro fallo se relanza con su causa real. */
    private OnvoPaymentIntent crearPaymentIntentFallback(int totalColones, String descripcion,
                                                         Map<String, String> metadata,
                                                         Throwable t) {
        throw relanzarFalloOnvo("crearPaymentIntent", t);
    }

    private OnvoPaymentMethod crearMetodoPagoSinpeFallback(String identificacion, String numeroE164,
                                                           String nombre, String email, Throwable t) {
        throw relanzarFalloOnvo("crearMetodoPagoSinpe", t);
    }

    private void confirmarPaymentIntentFallback(String intentId, String paymentMethodId, Throwable t) {
        throw relanzarFalloOnvo("confirmarPaymentIntent", t);
    }

    private String paymentIntentStatusFallback(String intentId, Throwable t) {
        throw relanzarFalloOnvo("paymentIntentPagado", t);
    }

    private Map<?, ?> lecturaFallback(String id, Throwable t) {
        throw relanzarFalloOnvo("lectura", t);
    }

    private OnvoCheckoutSession crearCheckoutSessionFallback(int totalColones, String descripcion,
                                                              String successUrl, String cancelUrl,
                                                              String customerEmail, Map<String, String> metadata,
                                                              Throwable t) {
        throw relanzarFalloOnvo("crearCheckoutSession", t);
    }

    private RuntimeException relanzarFalloOnvo(String operacion, Throwable t) {
        if (t instanceof io.github.resilience4j.circuitbreaker.CallNotPermittedException) {
            log.error("[onvo-circuit] OPEN {}: {}", operacion, t.getMessage());
        }
        return OnvoErrorSupport.relanzar(t);
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON_MOTIVO = new com.fasterxml.jackson.databind.ObjectMapper();

    /**
     * Motivo de un 4xx de ONVO apto para logs y para mostrar al admin: solo los campos code/type/message
     * del JSON, con ids que llevan dígitos enmascarados, números de 6+ dígitos ocultos y tope de largo.
     * Nunca el cuerpo crudo.
     */
    public static String motivoOnvo(String cuerpo) {
        if (cuerpo == null || cuerpo.isBlank()) return SIN_DETALLE;
        com.fasterxml.jackson.databind.JsonNode n;
        try {
            n = JSON_MOTIVO.readTree(cuerpo);
        } catch (Exception e) {
            return SIN_DETALLE;
        }
        if (n == null || !n.isObject()) return SIN_DETALLE;
        StringBuilder sb = new StringBuilder();
        for (String campo : List.of("code", "type", "message")) {
            com.fasterxml.jackson.databind.JsonNode v = n.get(campo);
            if (v == null || v.isNull()) continue;
            StringBuilder val = new StringBuilder();
            if (v.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode x : v) {
                    if (!val.isEmpty()) val.append(", ");
                    val.append(x.asText());
                }
            } else {
                val.append(v.asText());
            }
            if (!sb.isEmpty()) sb.append("; ");
            sb.append(campo).append('=').append(val);
        }
        if (sb.isEmpty()) return SIN_DETALLE;
        String r = sanearTokens(sb.toString());
        return r.length() > 300 ? r.substring(0, 300) + "…" : r;
    }

    private static final String SIN_DETALLE = "(sin detalle)";

    /**
     * Campo {@code code} de un 4xx de ONVO, tal cual (sin enmascarar), para compararlo por igualdad exacta.
     * null si el cuerpo no es JSON o no trae un {@code code} de texto.
     */
    public static String codigoOnvo(String cuerpo) {
        if (cuerpo == null || cuerpo.isBlank()) return null;
        try {
            com.fasterxml.jackson.databind.JsonNode n = JSON_MOTIVO.readTree(cuerpo);
            if (n == null || !n.isObject()) return null;
            com.fasterxml.jackson.databind.JsonNode v = n.get("code");
            return v != null && v.isTextual() ? v.asText().trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Oculta correos (cualquier token pegado a @), enmascara tokens con dígitos (ids) y oculta corridas de 6+ dígitos. */
    private static String sanearTokens(String texto) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < texto.length()) {
            int j = i;
            while (j < texto.length() && esTokenChar(texto.charAt(j))) j++;
            if (j == i) {
                out.append(texto.charAt(i++));
                continue;
            }
            String t = texto.substring(i, j);
            if (j < texto.length() && texto.charAt(j) == '@' || i > 0 && texto.charAt(i - 1) == '@') {
                out.append("***");
                i = j;
                continue;
            }
            int digitos = 0;
            for (char c : t.toCharArray()) if (Character.isDigit(c)) digitos++;
            if (digitos >= 6 && digitos == t.length()) out.append("***");
            else if (digitos > 0 && t.length() >= 12) out.append(enmascarar(t));
            else if (digitos >= 6) out.append("***");
            else out.append(t);
            i = j;
        }
        return out.toString();
    }

    private static boolean esTokenChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == '+';
    }

    /**
     * Ids de ONVO (sesión, payment intent) para logs: solo los primeros 4 y últimos 4 caracteres. Alcanza para
     * correlacionar con el dashboard de ONVO sin dejar el id completo en CloudWatch/Sentry.
     */
    public static String enmascarar(String id) {
        if (id == null) return "null";
        if (id.length() <= 8) return "****";
        return id.substring(0, 4) + "..." + id.substring(id.length() - 4);
    }
}
