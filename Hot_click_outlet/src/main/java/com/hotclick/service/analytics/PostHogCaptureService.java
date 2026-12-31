package com.hotclick.service.analytics;

import com.hotclick.model.Pago;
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
import java.util.Map;

/**
 * Captura server-side de eventos de dinero. El navegador pierde pedido_pagado
 * por adblockers y cierres de pestaña; el webhook no.
 *
 * <p>El servidor no conoce el consentimiento de analítica (vive en el navegador), así que el evento va anónimo:
 * {@code distinct_id} es una huella HMAC del número de pedido (estable para reintentos, sin revelar el número),
 * sin usuario, correo ni número de pedido.
 */
@Service
public class PostHogCaptureService {

    private static final Logger log = LoggerFactory.getLogger(PostHogCaptureService.class);
    private static final String EVENTO_PEDIDO_PAGADO = "pedido_pagado";

    private final RestTemplate restTemplate;
    private final String token;
    private final String host;
    private final byte[] claveHuella;

    @Autowired
    public PostHogCaptureService(
            RestTemplate restTemplate,
            @Value("${posthog.project-token:}") String token,
            @Value("${posthog.host:https://us.i.posthog.com}") String host,
            @Value("${jwt.secret:}") String jwtSecret) {
        this.restTemplate = restTemplate;
        this.token = token == null ? "" : token;
        this.host = host == null || host.isBlank() ? "https://us.i.posthog.com" : host;
        String material = jwtSecret != null && !jwtSecret.isBlank() ? jwtSecret : this.token;
        this.claveHuella = (material == null || material.isBlank() ? "hotclick-analitica" : material)
                .getBytes(StandardCharsets.UTF_8);
    }

    public PostHogCaptureService(RestTemplate restTemplate, String token, String host) {
        this(restTemplate, token, host, null);
    }

    @Async
    public void capturarPedidoPagado(Pedido pedido, Pago pago) {
        if (token.isBlank() || pedido == null) return;
        try {
            restTemplate.postForObject(urlCapture(), new HttpEntity<>(cuerpo(pedido, pago), jsonHeaders()), String.class);
        } catch (Exception e) {
            log.warn("[posthog] no se pudo enviar pedido_pagado: {}", e.getMessage());
        }
    }

    private Map<String, Object> cuerpo(Pedido pedido, Pago pago) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("api_key", token);
        body.put("event", EVENTO_PEDIDO_PAGADO);
        body.put("distinct_id", huella(pedido.getNumeroPedido()));
        body.put("properties", propiedades(pedido, pago));
        return body;
    }

    private static Map<String, Object> propiedades(Pedido pedido, Pago pago) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("$process_person_profile", false); // evento anónimo: PostHog no crea un perfil de persona
        properties.put("monto", pedido.getTotalPedido());
        properties.put("origen", pedido.getOrigen());
        if (pedido.getEmpresaId() != null) {
            properties.put("empresa_id", pedido.getEmpresaId());
        }
        if (pago != null && pago.getProveedor() != null) {
            properties.put("proveedor", pago.getProveedor());
        }
        return properties;
    }

    private String huella(String numeroPedido) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(claveHuella, "HmacSHA256"));
            byte[] raw = mac.doFinal(("posthog-pedido|" + (numeroPedido == null ? "" : numeroPedido))
                    .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw).substring(0, 32);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("no se pudo calcular la huella del pedido", e);
        }
    }

    private static HttpHeaders jsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private String urlCapture() {
        return host.replaceAll("/$", "") + "/capture/";
    }
}
