package com.hotclick.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Plugin;
import com.hotclick.model.PluginEvento;
import com.hotclick.repository.PluginEventoRepository;
import com.hotclick.repository.PluginRepository;
import com.hotclick.service.catalogo.UrlExternaSegura;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicReference;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Dispatches HOTCLICK events to registered webhook plugins.
 *
 * Called with @Async so the dispatch never blocks the main request thread.
 * Each dispatch is logged to plugin_evento_tb with its HTTP response code.
 *
 * Signature header: X-HOTCLICK-Signature: sha256=<hex-hmac>
 */
@Service
public class WebhookDispatcherService {

    private static final Logger log = LoggerFactory.getLogger(WebhookDispatcherService.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final HttpClient HTTP   = HttpClient.newBuilder()
        .connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();

    @Autowired private PluginRepository       pluginRepository;
    @Autowired private PluginEventoRepository pluginEventoRepository;
    @Autowired private ObjectMapper           objectMapper;

    /**
     * Fires all active WEBHOOK plugins of the given empresa that are subscribed to {@code evento}.
     * Each call is async and non-blocking from the caller's perspective.
     */
    @Async
    public void dispatch(Long empresaId, String evento, Map<String, Object> data) {
        if (empresaId == null) return;

        List<Plugin> plugins = pluginRepository.findByEmpresaIdAndActivoTrueOrderByNombreAsc(empresaId);
        for (Plugin plugin : plugins) {
            if (!"WEBHOOK".equals(plugin.getTipo())) continue;
            if (!isSubscribed(plugin.getEventosSuscritos(), evento)) continue;

            send(plugin, evento, data);
        }
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    // ── SSRF protection ───────────────────────────────────────────────────────

    private static final Set<String> BLOCKED_HOSTS = Set.of(
        "localhost", "127.0.0.1", "0.0.0.0", "::1"
    );

    /** Resolución DNS reemplazable en tests. */
    public interface Resolver { InetAddress[] resolver(String host) throws UnknownHostException; }
    public static final AtomicReference<Resolver> RESOLVER = new AtomicReference<>(InetAddress::getAllByName);

    /**
     * Validates that the URL is safe to call as an outbound webhook.
     * Throws IllegalArgumentException if the URL targets internal infrastructure.
     * Nota: la conexión HTTP final re-resuelve el DNS (java.net.http no permite fijar la IP),
     * por lo que queda una ventana TOCTOU residual entre esta validación y el envío.
     */
    public static void validateWebhookUrl(String url) {
        URI uri = validateUrlSyntax(url);
        // Reject private/loopback IPs by resolving all addresses of the hostname
        try {
            validateWebhookUrl(url, RESOLVER.get().resolver(uri.getHost()));
        } catch (IllegalArgumentException rethrow) {
            throw rethrow;
        } catch (Exception e) {
            throw new IllegalArgumentException("No se pudo resolver el host: " + uri.getHost());
        }
    }

    /** Valida esquema, host bloqueado y puerto; devuelve la URI parseada. */
    private static URI validateUrlSyntax(String url) {
        if (url == null || url.isBlank()) throw new IllegalArgumentException("URL requerida");
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            log.debug("[webhook] URL inválida: {}", e.getClass().getSimpleName());
            throw new IllegalArgumentException("URL inválida");
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Solo se permiten URLs http/https");
        }
        String host = uri.getHost();
        if (host == null) throw new IllegalArgumentException("URL sin host");
        if (BLOCKED_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("URL apunta a host restringido: " + host);
        }
        // Reject common internal ports before DNS (DNS can fail in CI for fake hosts)
        int port = uri.getPort();
        if (port > 0 && Set.of(22, 3306, 5432, 6379, 8500, 9200, 27017).contains(port)) {
            throw new IllegalArgumentException("Puerto interno restringido: " + port);
        }
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("URL con credenciales no permitida: " + host);
        }
        return uri;
    }

    /** Variante con resolución pre-hecha (para tests); valida sintaxis y rechaza cualquier IP interna. */
    static void validateWebhookUrl(String url, InetAddress[] ips) {
        validateUrlSyntax(url);
        if (ips == null || ips.length == 0) throw new IllegalArgumentException("No se pudo resolver el host");
        for (InetAddress addr : ips) {
            if (UrlExternaSegura.esInterna(addr)) {
                throw new IllegalArgumentException("URL apunta a red privada");
            }
        }
    }

    private void send(Plugin plugin, String evento, Map<String, Object> data) {
        PluginEvento log_entry = new PluginEvento();
        log_entry.setPlugin(plugin);
        log_entry.setEvento(evento);

        try {
            validateWebhookUrl(plugin.getUrl());

            Map<String, Object> body = Map.of(
                "evento",     evento,
                "empresa_id", plugin.getEmpresa().getId(),
                "timestamp",  System.currentTimeMillis() / 1000,
                "data",       data
            );
            String json = objectMapper.writeValueAsString(body);
            // Solo guardar metadatos en el log — nunca PII del cliente
            log_entry.setPayload(objectMapper.writeValueAsString(Map.of(
                "evento",     evento,
                "empresa_id", plugin.getEmpresa().getId(),
                "timestamp",  body.get("timestamp")
            )));

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(plugin.getUrl()))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("User-Agent", "HOTCLICK-Webhooks/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));

            if (plugin.getSecretoHmac() != null && !plugin.getSecretoHmac().isBlank()) {
                reqBuilder.header("X-HOTCLICK-Signature", "sha256=" + hmac(json, plugin.getSecretoHmac()));
            }

            HttpResponse<String> response = HTTP.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            log_entry.setCodigoRespuesta(response.statusCode());
            log_entry.setEstado(response.statusCode() >= 200 && response.statusCode() < 300 ? "ENVIADO" : "FALLIDO");

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            marcarWebhookFallido(log_entry, plugin, evento, e);
        } catch (Exception e) {
            marcarWebhookFallido(log_entry, plugin, evento, e);
        }

        pluginEventoRepository.save(log_entry);
    }

    private void marcarWebhookFallido(PluginEvento logEntry, Plugin plugin, String evento, Exception e) {
        logEntry.setEstado("FALLIDO");
        String msg = e.getMessage() != null ? e.getMessage() : "Error desconocido";
        logEntry.setMensajeError(msg.substring(0, Math.min(msg.length(), 490)));
        log.warn("Webhook fallo plugin={} evento={}: {}", plugin.getId(), evento, e.getMessage());
    }

    private boolean isSubscribed(String eventosSuscritos, String evento) {
        if (eventosSuscritos == null || eventosSuscritos.isBlank() || "[]".equals(eventosSuscritos.trim())) return false;
        return eventosSuscritos.contains("\"" + evento + "\"") || eventosSuscritos.contains("\"*\"");
    }

    private String hmac(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }
}
