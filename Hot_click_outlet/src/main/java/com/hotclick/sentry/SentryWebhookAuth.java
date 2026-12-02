package com.hotclick.sentry;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Autenticación del webhook de Sentry (hallazgo 1, auditoría 2026-12-01).
 *
 * <ul>
 *   <li>Fail-closed: sin secreto configurado se rechaza todo.</li>
 *   <li>El secreto viaja en un header, nunca en la query (los logs de acceso guardan la URL).</li>
 *   <li>Se acepta {@code Sentry-Hook-Signature} (HMAC-SHA256 hex del cuerpo con el secreto, como lo
 *       firma una integración interna de Sentry) o {@code X-Webhook-Secret} con el secreto.</li>
 *   <li>Toda comparación es de tiempo constante ({@link MessageDigest#isEqual}).</li>
 * </ul>
 */
public final class SentryWebhookAuth {

    public static final String HEADER_FIRMA = "Sentry-Hook-Signature";
    public static final String HEADER_SECRETO = "X-Webhook-Secret";

    private SentryWebhookAuth() {}

    public static boolean autorizado(String secretoConfigurado, String secretoHeader, String firmaHeader, byte[] cuerpo) {
        if (secretoConfigurado == null || secretoConfigurado.isBlank()) return false;
        boolean ok = false;
        if (firmaHeader != null && !firmaHeader.isBlank()) {
            byte[] esperado = hmacHex(secretoConfigurado, cuerpo == null ? new byte[0] : cuerpo);
            byte[] recibido = firmaHeader.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
            ok = MessageDigest.isEqual(esperado, recibido);
        }
        if (!ok && secretoHeader != null && !secretoHeader.isEmpty()) {
            // Se comparan los SHA-256 para que el largo del secreto tampoco se filtre por tiempo.
            ok = MessageDigest.isEqual(sha256(secretoConfigurado), sha256(secretoHeader));
        }
        return ok;
    }

    static byte[] hmacHex(String secreto, byte[] cuerpo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(cuerpo)).getBytes(StandardCharsets.US_ASCII);
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA256 no disponible", e);
        }
    }

    private static byte[] sha256(String valor) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
