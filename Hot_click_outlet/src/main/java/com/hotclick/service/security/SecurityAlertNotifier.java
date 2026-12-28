package com.hotclick.service.security;

import com.hotclick.model.SecurityAlert;
import com.hotclick.repository.SecurityAlertRepository;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.TelegramService;
import com.hotclick.utils.Constants;
import com.hotclick.utils.IpEnmascarada;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Component
public class SecurityAlertNotifier {

    private static final Logger log = LoggerFactory.getLogger(SecurityAlertNotifier.class);
    private static final long ALERT_COOLDOWN_MS = 300_000L;
    private static final String SITIO = "https://hotclick.lat";

    /** Base de los enlaces al panel. Inicializada para que las pruebas que crean la clase con {@code new} también funcionen. */
    @Value("${app.url:" + SITIO + "}")
    private String appUrl = SITIO;

    private final SecurityAlertRepository alertRepo;
    private final ResendEmailService emailService;
    private final SecurityRateWindowTracker tracker;
    private final TelegramService telegramService;

    @Value("${security.alert.email:hotclick.cr@gmail.com}")
    private String securityAlertEmail;

    public SecurityAlertNotifier(SecurityAlertRepository alertRepo,
                                 ResendEmailService emailService,
                                 SecurityRateWindowTracker tracker,
                                 TelegramService telegramService) {
        this.alertRepo = alertRepo;
        this.emailService = emailService;
        this.tracker = tracker;
        this.telegramService = telegramService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void generateAlert(String alertType, SecurityEventSeverity severity,
                              String ip, Long userId, String message, String details) {
        String cooldownKey = alertType + ":" + (ip != null ? ip : "user:" + userId);
        long now = System.currentTimeMillis();
        if (tracker.isAlertCoolingDown(cooldownKey, now, ALERT_COOLDOWN_MS)) {
            return;
        }
        tracker.markAlertCooldown(cooldownKey, now);

        try {
            SecurityAlert alert = new SecurityAlert();
            alert.setAlertType(alertType);
            alert.setSeverity(severity.name());
            alert.setIpAddress(ip);
            alert.setUserId(userId);
            alert.setMessage(message);
            alert.setDetails(details);
            alert.setResolved(false);
            alert.setCreatedAt(LocalDateTime.now(Constants.ZONA_CR));
            alertRepo.save(alert);

            // La IP completa queda solo en la tabla de alertas (panel admin); logs, correo y Telegram la llevan enmascarada.
            log.warn("[SEC-ALERT] type={} severity={} ip={} userId={} msg={}",
                alertType, severity, IpEnmascarada.enmascarar(ip), userId, IpEnmascarada.enmascararEnTexto(message));

            if (severity == SecurityEventSeverity.CRITICAL || severity == SecurityEventSeverity.HIGH) {
                notificarPorEmail(alertType, severity, ip, message, details);
                telegramService.enviar(severity + " " + alertType + "\n" + IpEnmascarada.enmascararEnTexto(message));
            }
        } catch (Exception e) {
            log.error("[SEC-ALERT] Failed to persist alert type={}: {}", alertType, e.getMessage());
        }
    }

    private void notificarPorEmail(String alertType, SecurityEventSeverity severity,
                                   String ip, String message, String details) {
        String enlaceSeguridad = enlaceSeguridad();
        Thread.ofVirtual().start(() -> {
            try {
                String asunto = "[HOTCLICK SEGURIDAD] " + severity + " — " + alertType;
                String html = "<div style='font-family:sans-serif;max-width:600px'>" +
                    "<h2 style='color:" + (severity == SecurityEventSeverity.CRITICAL ? "#dc2626" : "#d97706") + "'>" +
                    "Alerta de seguridad: " + alertType + "</h2>" +
                    "<table style='border-collapse:collapse;width:100%'>" +
                    "<tr><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Severidad</td>" +
                    "<td style='padding:6px 12px'>" + severity + "</td></tr>" +
                    "<tr style='background:#f9fafb'><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>IP</td>" +
                    "<td style='padding:6px 12px'>" + (ip != null ? IpEnmascarada.enmascarar(ip) : "—") + "</td></tr>" +
                    "<tr><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Mensaje</td>" +
                    "<td style='padding:6px 12px'>" + IpEnmascarada.enmascararEnTexto(message) + "</td></tr>" +
                    "<tr style='background:#f9fafb'><td style='padding:6px 12px;font-weight:bold;color:#6b7280'>Detalle</td>" +
                    "<td style='padding:6px 12px'>" + IpEnmascarada.enmascararEnTexto(details) + "</td></tr>" +
                    "</table>" +
                    "<p style='margin-top:16px;color:#6b7280;font-size:12px'>Ver todas las alertas en " +
                    "<a href='" + enlaceSeguridad + "'>Security Center</a></p>" +
                    "</div>";
                emailService.send(securityAlertEmail, asunto, html);
            } catch (Exception e) {
                log.warn("[SEC-ALERT] No se pudo enviar email de alerta type={}: {}", alertType, e.getMessage());
            }
        });
    }

    /** Enlace al Security Center del panel sobre {@code app.url} (sin barra final). */
    private String enlaceSeguridad() {
        String base = appUrl == null || appUrl.isBlank() ? SITIO : appUrl;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/plataforma/seguridad";
    }
}
