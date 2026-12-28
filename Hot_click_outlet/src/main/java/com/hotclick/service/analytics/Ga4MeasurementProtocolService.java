package com.hotclick.service.analytics;

import com.hotclick.model.Pedido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GA4 Measurement Protocol — purchase server-side (adblock-resistant).
 *
 * <p>El servidor no conoce el consentimiento de analítica, así que el evento va anónimo: el
 * {@code transaction_id} es una huella HMAC del número de pedido (estable para deduplicar reintentos, sin revelar el
 * número), y {@code client_id} es aleatorio, sin usuario.
 */
@Service
public class Ga4MeasurementProtocolService {

    private static final Logger log = LoggerFactory.getLogger(Ga4MeasurementProtocolService.class);
    private static final String MP_URL = "https://www.google-analytics.com/mp/collect";

    private final RestTemplate restTemplate;
    private final String measurementId;
    private final String apiSecret;
    private final boolean enabled;
    private final byte[] claveHuella;

    @Autowired
    public Ga4MeasurementProtocolService(
            RestTemplate restTemplate,
            @Value("${ga4.measurement-id:}") String measurementId,
            @Value("${ga4.mp-api-secret:}") String apiSecret,
            @Value("${jwt.secret:}") String jwtSecret) {
        this.restTemplate = restTemplate;
        this.measurementId = measurementId == null ? "" : measurementId.trim();
        this.apiSecret = apiSecret == null ? "" : apiSecret.trim();
        this.enabled = !this.measurementId.isBlank() && !this.apiSecret.isBlank();
        String material = jwtSecret != null && !jwtSecret.isBlank() ? jwtSecret : this.apiSecret;
        this.claveHuella = (material == null || material.isBlank() ? "hotclick-analitica" : material)
                .getBytes(StandardCharsets.UTF_8);
    }

    public Ga4MeasurementProtocolService(RestTemplate restTemplate, String measurementId, String apiSecret) {
        this(restTemplate, measurementId, apiSecret, null);
    }

    @Async
    public void enviarPurchase(Pedido pedido) {
        if (!enabled || pedido == null) return;
        try {
            String url = MP_URL + "?measurement_id=" + measurementId + "&api_secret=" + apiSecret;
            restTemplate.postForObject(url, new HttpEntity<>(cuerpo(pedido), jsonHeaders()), String.class);
            log.info("[ga4-mp] purchase enviado pedido={}", pedido.getNumeroPedido());
        } catch (Exception e) {
            log.warn("[ga4-mp] fallo purchase: {}", e.getMessage());
        }
    }

    private Map<String, Object> cuerpo(Pedido pedido) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("currency", "CRC");
        params.put("value", pedido.getTotalPedido() != null ? pedido.getTotalPedido() : 0);
        params.put("transaction_id", huella(pedido.getNumeroPedido()));
        if (pedido.getEmpresaId() != null) {
            params.put("empresa_id", pedido.getEmpresaId());
        }

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("name", "purchase");
        event.put("params", params);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("client_id", java.util.UUID.randomUUID().toString());
        body.put("events", List.of(event));
        return body;
    }

    private String huella(String numeroPedido) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(claveHuella, "HmacSHA256"));
            byte[] raw = mac.doFinal(("ga4-purchase|" + (numeroPedido == null ? "" : numeroPedido))
                    .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw).substring(0, 32);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("no se pudo calcular la huella del pedido", e);
        }
    }

    private static HttpHeaders jsonHeaders() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }
}
