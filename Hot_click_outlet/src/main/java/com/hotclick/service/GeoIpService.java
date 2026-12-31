package com.hotclick.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.security.SecurityEventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import com.hotclick.utils.CorreoEnmascarado;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.nio.ByteBuffer;
import java.io.IOException;
import jakarta.annotation.PostConstruct;

/**
 * Verifica dos fuentes de riesgo en cada login exitoso:
 *
 *  1. Geolocalización — detecta ISP/org de centros penitenciarios. Apagada por defecto:
 *     exige hotclick.geoip.enabled=true y una URL https en hotclick.geoip.url.
 *  2. AbuseIPDB       — reputación: score 0-100. Solo con abuseipdb.api.key.
 *
 * La IP nunca sale sin cifrar ni se escribe en los logs de esta clase. Las llamadas corren
 * en un Virtual Thread para no bloquear el login. Resultados se cachean en memoria por IP.
 */
@Service
public class GeoIpService {

    private static final Logger log = LoggerFactory.getLogger(GeoIpService.class);

    private final SecurityDetectionService detectionService;
    private final SecurityAuditService     auditService;
    private final ObjectMapper             objectMapper;

    @Value("${abuseipdb.api.key:}")
    private String abuseIpDbKey;

    @Value("${hotclick.geoip.enabled:false}")
    private boolean geoIpEnabled;

    /** Plantilla https con {ip}; la respuesta debe traer status, country, regionName, city, isp y org. */
    @Value("${hotclick.geoip.url:}")
    private String geoIpUrl;

    public GeoIpService(SecurityDetectionService detectionService,
                        SecurityAuditService auditService,
                        ObjectMapper objectMapper) {
        this.detectionService = detectionService;
        this.auditService     = auditService;
        this.objectMapper     = objectMapper;
    }

    // Cache: IP → es de riesgo (true = ya generó alerta, false = limpia).
    // Caffeine con tope de entradas y vencimiento por escritura (24 h).
    private final Cache<String, Boolean> prisonCache = Caffeine.newBuilder()
        .maximumSize(TOPE_CACHE_ENTRADAS)
        .expireAfterWrite(TTL_CACHE)
        .build();
    private final Cache<String, Integer> abuseCache = Caffeine.newBuilder()
        .maximumSize(TOPE_CACHE_ENTRADAS)
        .expireAfterWrite(TTL_CACHE)
        .build();

    /** Nunca más de esta cantidad de consultas externas en vuelo. */
    private static final int MAX_CONSULTAS_SIMULTANEAS = 4;
    /** Espera máxima por un permiso; sin permiso la consulta se descarta. */
    private static final Duration ESPERA_PERMISO = Duration.ofSeconds(10);
    private final Semaphore consultasExternas = new Semaphore(MAX_CONSULTAS_SIMULTANEAS, true);
    private static final Duration INTERVALO_AVISO_TOPE = Duration.ofMinutes(1);
    private final AtomicLong ultimoAvisoTope = new AtomicLong();

    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(2))
        .followRedirects(HttpClient.Redirect.NEVER) // una redirección no puede llevar la IP a http
        .build();

    private static final Duration TIMEOUT_CONSULTA = Duration.ofSeconds(3);
    /** Tope de entradas y vencimiento de las cachés en memoria. */
    static final long TOPE_CACHE_ENTRADAS = 10_000;
    private static final Duration TTL_CACHE = Duration.ofHours(24);
    /** Tope de la respuesta de un proveedor: una ficha de geolocalización pesa menos de 2 KB. */
    static final int MAX_BYTES_RESPUESTA = 64 * 1024;
    private static final String   MARCADOR_IP      = "{ip}";
    private static final String   ESQUEMA_CIFRADO  = "https://";

    // Keywords en ISP/org que indican centros de privación de libertad
    private static final List<String> PRISON_KEYWORDS = List.of(
        // Español
        "cárcel", "carcel", "penitenciar", "prisión", "prision",
        "privado de libertad", "centro de detención", "centro de detencion",
        "sistema penitenciario", "reclusorio", "correccional",
        "ministerio de justicia y paz",
        // English
        "prison", "jail", "correctional", "detention center",
        "department of corrections", "bureau of prisons",
        "state prison", "federal prison", "county jail",
        "correction facility", "penitentiary"
    );

    // Score de AbuseIPDB a partir del cual se genera alerta
    private static final int ABUSE_SCORE_HIGH     = 50;  // → alerta HIGH
    private static final int ABUSE_SCORE_CRITICAL = 75;  // → alerta CRITICAL

    // IPs privadas/locales que se omiten
    private static final Set<String> PRIVATE_PREFIXES = Set.of(
        "127.", "10.", "192.168.", "::1", "0:0:0:0:0:0:0:1",
        "172.16.", "172.17.", "172.18.", "172.19.", "172.20.",
        "172.21.", "172.22.", "172.23.", "172.24.", "172.25.",
        "172.26.", "172.27.", "172.28.", "172.29.", "172.30.", "172.31."
    );

    /** Lanza las verificaciones activas en paralelo. No bloquea el hilo del login. */
    public void checkAsync(String ip, Long userId, String email) {
        if (ip == null || isPrivate(ip)) return;
        if (!geoIpActivo() && !abuseIpDbActivo()) return;
        Thread.ofVirtual().start(() -> {
            CompletableFuture<Void> geo   = CompletableFuture.runAsync(() -> checkGeoIp(ip, userId, email));
            CompletableFuture<Void> abuse = CompletableFuture.runAsync(() -> checkAbuseIpDb(ip, userId, email));
            CompletableFuture.allOf(geo, abuse).join();
        });
    }

    /** Encendida y con una URL válida: cualquier otra cosa equivale a apagada. */
    private boolean geoIpActivo() {
        return geoIpEnabled && urlGeoValida(geoIpUrl);
    }

    /**
     * https, host fijo (sin {ip}, sin usuario:contraseña) y {ip} solo en la ruta o los parámetros.
     * Así la IP de quien inicia sesión nunca decide a qué servidor nos conectamos.
     */
    static boolean urlGeoValida(String url) {
        if (url == null || !url.regionMatches(true, 0, ESQUEMA_CIFRADO, 0, ESQUEMA_CIFRADO.length())) return false;
        String resto = url.substring(ESQUEMA_CIFRADO.length());
        int fin = resto.length();
        for (char c : new char[] {'/', '?', '#'}) {
            int i = resto.indexOf(c);
            if (i >= 0 && i < fin) fin = i;
        }
        String autoridad = resto.substring(0, fin);
        if (autoridad.isBlank() || autoridad.contains(MARCADOR_IP) || autoridad.contains("@")
            || autoridad.contains("{") || autoridad.contains("}")) return false;
        return resto.substring(fin).contains(MARCADOR_IP);
    }

    /** Un aviso al arrancar si está encendida pero la URL no sirve (sin escribir la URL: puede llevar una clave). */
    @PostConstruct
    void avisarSiLaUrlEsInvalida() {
        if (geoIpEnabled && !urlGeoValida(geoIpUrl)) {
            log.warn("[GEOIP] hotclick.geoip.enabled=true pero hotclick.geoip.url no es válida "
                + "(debe ser https, con host fijo y {ip} en la ruta o los parámetros): la geolocalización queda apagada");
        }
    }

    /**
     * Envía la petición con un límite TOTAL de tiempo (encabezados y cuerpo) y de tamaño.
     * Al vencer se cancela la consulta. Devuelve null si el estado no es 200.
     */
    private String consultar(HttpRequest req) throws Exception {
        CompletableFuture<HttpResponse<String>> futuro =
            http.sendAsync(req, info -> suscriptorLimitado(MAX_BYTES_RESPUESTA));
        try {
            HttpResponse<String> resp = futuro.get(TIMEOUT_CONSULTA.toSeconds(), TimeUnit.SECONDS);
            return resp.statusCode() == 200 ? resp.body() : null;
        } catch (java.util.concurrent.TimeoutException e) {
            futuro.cancel(true);
            throw e;
        } catch (InterruptedException e) {
            futuro.cancel(true);
            throw e;
        }
    }

    /** Lee el cuerpo como texto y corta la conexión si supera el tope. */
    static HttpResponse.BodySubscriber<String> suscriptorLimitado(int max) {
        HttpResponse.BodySubscriber<String> base = HttpResponse.BodySubscribers.ofString(java.nio.charset.StandardCharsets.UTF_8);
        return new HttpResponse.BodySubscriber<>() {
            private Flow.Subscription suscripcion;
            private int total;
            private boolean cortado;

            @Override public java.util.concurrent.CompletionStage<String> getBody() { return base.getBody(); }

            @Override public void onSubscribe(Flow.Subscription s) {
                suscripcion = s;
                base.onSubscribe(s);
            }

            @Override public void onNext(List<ByteBuffer> items) {
                if (cortado) return;
                for (ByteBuffer b : items) total += b.remaining();
                if (total > max) {
                    cortado = true;
                    suscripcion.cancel();
                    base.onError(new IOException("respuesta demasiado grande"));
                    return;
                }
                base.onNext(items);
            }

            @Override public void onError(Throwable t) { if (!cortado) base.onError(t); }
            @Override public void onComplete() { if (!cortado) base.onComplete(); }
        };
    }

    private boolean abuseIpDbActivo() {
        return abuseIpDbKey != null && !abuseIpDbKey.isBlank();
    }

    // ── Check 1: geolocalización / prisión ───────────────────────────────────

    private void checkGeoIp(String ip, Long userId, String email) {
        if (!geoIpActivo()) return;
        if (Boolean.FALSE.equals(prisonCache.getIfPresent(ip))) return;

        boolean permiso = false;
        try {
            permiso = pedirPermiso("[GEOIP]");
            if (!permiso) return;

            String url = geoIpUrl.replace(MARCADOR_IP, ip);

            String cuerpo = consultar(HttpRequest.newBuilder().uri(URI.create(url))
                .timeout(TIMEOUT_CONSULTA).GET().build());
            if (cuerpo == null) return;

            JsonNode node = objectMapper.readTree(cuerpo);
            if (!"success".equalsIgnoreCase(node.path("status").asText())) return;

            String isp    = node.path("isp").asText("").toLowerCase(Locale.ROOT);
            String org    = node.path("org").asText("").toLowerCase(Locale.ROOT);
            String city   = node.path("city").asText("");
            String region = node.path("regionName").asText("");
            String country= node.path("country").asText("");

            boolean isPrison = PRISON_KEYWORDS.stream()
                .anyMatch(k -> isp.contains(k) || org.contains(k));

            prisonCache.put(ip, isPrison);
            if (!isPrison) return;

            String location = city + ", " + region + ", " + country;
            String message  = "Acceso desde posible centro penitenciario — IP " + ip;
            String details  = "Ubicación: " + location
                + " | ISP: " + node.path("isp").asText()
                + " | Org: " + node.path("org").asText()
                + (email != null ? " | Usuario: " + CorreoEnmascarado.enmascarar(email) : "");

            detectionService.generateAlert("PRISON_IP_DETECTED",
                SecurityEventSeverity.CRITICAL, ip, userId, message, details);
            auditService.logDetection(SecurityEventType.PRISON_IP_DETECTED,
                SecurityEventSeverity.CRITICAL, ip, userId, details);

            log.warn("[GEOIP] Posible centro penitenciario isp={} org={} userId={} email={}",
                isp, org, userId, CorreoEnmascarado.enmascarar(email));

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Solo la clase: el mensaje puede traer la URL con la IP
            log.debug("[GEOIP] Consulta fallida: {}", e.getClass().getSimpleName());
        } finally {
            if (permiso) consultasExternas.release();
        }
    }

    /** Espera hasta 10 s un permiso; sin permiso descarta la consulta y avisa (sin la IP). */
    private boolean pedirPermiso(String etiqueta) throws InterruptedException {
        boolean ok = consultasExternas.tryAcquire(ESPERA_PERMISO.toSeconds(), TimeUnit.SECONDS);
        if (!ok && tocaAvisarTope()) {
            log.warn("{} Tope de {} consultas simultáneas alcanzado: la consulta se descarta",
                etiqueta, MAX_CONSULTAS_SIMULTANEAS);
        }
        return ok;
    }

    /** Un aviso por minuto como máximo: con el tope saturado, un aviso por consulta inundaría el log. */
    private boolean tocaAvisarTope() {
        long ahora = System.currentTimeMillis();
        long anterior = ultimoAvisoTope.get();
        return ahora - anterior >= INTERVALO_AVISO_TOPE.toMillis() && ultimoAvisoTope.compareAndSet(anterior, ahora);
    }

    // ── Check 2: AbuseIPDB — reputación de la IP ─────────────────────────────

    private void checkAbuseIpDb(String ip, Long userId, String email) {
        if (!abuseIpDbActivo()) return;

        // Si el score ya está cacheado y es bajo, no repetir
        Integer cached = abuseCache.getIfPresent(ip);
        if (cached != null && cached < ABUSE_SCORE_HIGH) return;

        boolean permiso = false;
        try {
            permiso = pedirPermiso("[ABUSEIPDB]");
            if (!permiso) return;

            String url = "https://api.abuseipdb.com/api/v2/check"
                + "?ipAddress=" + ip + "&maxAgeInDays=90";

            String cuerpo = consultar(HttpRequest.newBuilder().uri(URI.create(url))
                .header("Key", abuseIpDbKey)
                .header("Accept", "application/json")
                .timeout(TIMEOUT_CONSULTA).GET().build());
            if (cuerpo == null) return;

            JsonNode data   = objectMapper.readTree(cuerpo).path("data");
            int score       = data.path("abuseConfidenceScore").asInt(0);
            int totalReports= data.path("totalReports").asInt(0);
            String isp      = data.path("isp").asText("—");
            String usageType= data.path("usageType").asText("—");
            String country  = data.path("countryCode").asText("—");

            abuseCache.put(ip, score);

            if (score < ABUSE_SCORE_HIGH) return;

            SecurityEventSeverity sev = score >= ABUSE_SCORE_CRITICAL
                ? SecurityEventSeverity.CRITICAL
                : SecurityEventSeverity.HIGH;

            String message = "IP con reputación abusiva detectada — score " + score + "/100 — IP " + ip;
            String details = "Score: " + score + "/100"
                + " | Reportes totales: " + totalReports
                + " | ISP: " + isp
                + " | Tipo de uso: " + usageType
                + " | País: " + country
                + (email != null ? " | Usuario: " + CorreoEnmascarado.enmascarar(email) : "");

            detectionService.generateAlert("ABUSIVE_IP_DETECTED",
                sev, ip, userId, message, details);
            auditService.logDetection(SecurityEventType.ABUSIVE_IP_DETECTED,
                sev, ip, userId, details);

            log.warn("[ABUSEIPDB] Abusive IP score={} isp={} userId={} email={}",
                score, isp, userId, CorreoEnmascarado.enmascarar(email));

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.debug("[ABUSEIPDB] Consulta fallida: {}", e.getClass().getSimpleName());
        } finally {
            if (permiso) consultasExternas.release();
        }
    }

    private boolean isPrivate(String ip) {
        return PRIVATE_PREFIXES.stream().anyMatch(ip::startsWith);
    }
}
