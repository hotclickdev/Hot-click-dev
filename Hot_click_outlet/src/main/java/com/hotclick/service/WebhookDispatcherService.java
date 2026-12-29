package com.hotclick.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Plugin;
import com.hotclick.model.PluginEvento;
import com.hotclick.repository.PluginEventoRepository;
import com.hotclick.repository.PluginRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetAddress;
import java.net.URI;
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
        .connectTimeout(TIMEOUT)
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();

    @Autowired private PluginRepository       pluginRepository;
    @Autowired private PluginEventoRepository pluginEventoRepository;
    @Autowired private ObjectMapper           objectMapper;

    /**
     * Fires all active WEBHOOK plugins of the given empresa that are subscribed to {@code evento}.
     * Each call is async and non-blocking from the caller's perspective.
     */
    @Async
    @Transactional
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

    /**
     * Validates that the URL is safe to call as an outbound webhook.
     * Throws IllegalArgumentException if the URL targets internal infrastructure.
     */
    public static void validateWebhookUrl(String url) {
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
        // Reject private/loopback IPs by resolving all A/AAAA records of the hostname
        // (mitiga registros mixtos; ojo: HTTP.send re-resuelve el DNS, por lo que un
        // DNS rebinding entre esta validación y el envío no queda cubierto aquí)
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (isInternalAddress(addr)) {
                    throw new IllegalArgumentException("URL apunta a red privada: " + host);
                }
            }
        } catch (IllegalArgumentException rethrow) {
            throw rethrow;
        } catch (Exception e) {
            throw new IllegalArgumentException("No se pudo resolver el host: " + host);
        }
    }

    private static InetAddress embedV4(byte[] v4) {
        try {
            return InetAddress.getByAddress(v4);
        } catch (Exception e) {
            throw new IllegalArgumentException("IP inválida", e);
        }
    }

    private static boolean isInternalAddress(InetAddress addr) {
        if (addr.isLoopbackAddress() || addr.isSiteLocalAddress()
                || addr.isLinkLocalAddress() || addr.isAnyLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] b = addr.getAddress();
        if (b.length == 4) {
            int o0 = b[0] & 0xFF, o1 = b[1] & 0xFF;
            if (o0 == 0                                    // 0.0.0.0/8
                    || o0 == 100 && (o1 & 0xC0) == 64      // 100.64.0.0/10 (CGNAT)
                    || o0 == 192 && o1 == 0                // 192.0.0.0/24
                    || o0 == 198 && (o1 & 0xFE) == 18      // 198.18.0.0/15
                    || o0 >= 224                           // multicast/reservado
                    || o0 == 169 && o1 == 254) {           // metadata cloud
                return true;
            }
            return false;
        }
        // IPv6
        if (b.length == 16) {
            boolean zeroPrefix = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) { zeroPrefix = false; break; }
            // IPv4-mapped ::ffff:a.b.c.d
            if (zeroPrefix && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) {
                return isInternalAddress(embedV4(new byte[] { b[12], b[13], b[14], b[15] }));
            }
            // NAT64 64:ff9b::/96
            if ((b[0] & 0xFF) == 0 && (b[1] & 0xFF) == 0x64 && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B) {
                boolean zeroMiddle = true;
                for (int i = 4; i <= 11; i++) if (b[i] != 0) { zeroMiddle = false; break; }
                if (zeroMiddle) {
                    return isInternalAddress(embedV4(new byte[] { b[12], b[13], b[14], b[15] }));
                }
            }
            // 6to4 2002::/16 (embedded IPv4)
            if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x02) {
                return isInternalAddress(embedV4(new byte[] { b[2], b[3], b[4], b[5] }));
            }
            // ULA fc00::/7
            if ((b[0] & 0xFE) == 0xFC) return true;
        }
        return false;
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
