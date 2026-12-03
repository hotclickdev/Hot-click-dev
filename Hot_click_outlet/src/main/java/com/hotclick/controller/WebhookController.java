package com.hotclick.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.sentry.SentryWebhookAuth;
import com.hotclick.sentry.SentryWebhookService;
import com.hotclick.service.TelegramService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/api/webhooks")
public class WebhookController {

    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final TelegramService telegramService;
    private final SentryWebhookService sentryWebhookService;
    private final String uptimeWebhookSecret;
    private final String sentryWebhookSecret;
    private final ObjectMapper objectMapper;

    public WebhookController(
            TelegramService telegramService,
            SentryWebhookService sentryWebhookService,
            ObjectMapper objectMapper,
            @Value("${uptime.webhook-secret:}") String uptimeWebhookSecret,
            @Value("${sentry.webhook-secret:}") String sentryWebhookSecret) {
        this.telegramService = telegramService;
        this.sentryWebhookService = sentryWebhookService;
        this.objectMapper = objectMapper;
        this.uptimeWebhookSecret = uptimeWebhookSecret;
        this.sentryWebhookSecret = sentryWebhookSecret;
    }

    @PostMapping("/uptime")
    public ResponseEntity<Map<String, String>> recibirWebhookUptime(
            @RequestParam(required = false) String secret,
            @RequestParam(required = false) String monitorFriendlyName,
            @RequestParam(required = false) String monitorURL,
            @RequestParam(required = false) String alertType,
            @RequestParam(required = false) String alertDetails) {

        if (uptimeWebhookSecret.isBlank() || secret == null || !MessageDigest.isEqual(
                uptimeWebhookSecret.getBytes(StandardCharsets.UTF_8), secret.getBytes(StandardCharsets.UTF_8))) {
            log.warn("Webhook UptimeRobot: secret invalido o no configurado");
            return ResponseEntity.status(401).body(Map.of("error", "unauthorized"));
        }

        boolean caido = "1".equals(alertType);
        String estado = caido ? "[ALERTA] SERVIDOR CAIDO" : "[OK] SERVIDOR RECUPERADO";
        String mensaje = String.format(
                "*%s*\n\n*Detectado por:* UptimeRobot\n*Monitor:* %s\n*URL:* %s%s",
                estado,
                monitorFriendlyName != null ? monitorFriendlyName : "-",
                monitorURL != null ? monitorURL : "-",
                alertDetails != null && !alertDetails.isBlank() ? "\n*Detalle:* " + alertDetails : "");

        telegramService.enviar(mensaje);
        log.info("Webhook UptimeRobot: alerta tipo={} monitor={}", alertType, monitorFriendlyName);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    @PostMapping("/payxpert")
    public ResponseEntity<Void> payxpertWebhookArchivado(@RequestBody(required = false) String body) {
        return ResponseEntity.status(HttpStatus.GONE).build();
    }

    /**
     * Hallazgo 1 (auditoría 2026-12-01): el secreto va en header ({@code Sentry-Hook-Signature} HMAC del
     * cuerpo, o {@code X-Webhook-Secret}), se compara en tiempo constante y, sin secreto configurado, se
     * rechaza todo. {@code ?secret=} ya no se acepta (quedaba en logs de acceso).
     */
    @PostMapping("/sentry")
    public ResponseEntity<Map<String, String>> recibirWebhookSentry(
            @RequestHeader(value = SentryWebhookAuth.HEADER_SECRETO, required = false) String secretoHeader,
            @RequestHeader(value = SentryWebhookAuth.HEADER_FIRMA, required = false) String firmaHeader,
            @RequestBody(required = false) byte[] cuerpo) {

        if (!SentryWebhookAuth.autorizado(sentryWebhookSecret, secretoHeader, firmaHeader, cuerpo)) {
            log.warn("Webhook Sentry: secreto o firma inválidos, o secreto no configurado");
            return ResponseEntity.status(401).body(Map.of("error", "unauthorized"));
        }

        Map<String, Object> body;
        try {
            body = cuerpo == null || cuerpo.length == 0 ? Map.of()
                : objectMapper.readValue(cuerpo, new TypeReference<Map<String, Object>>() {});
        } catch (java.io.IOException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "invalid body"));
        }
        sentryWebhookService.procesar(body);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}
