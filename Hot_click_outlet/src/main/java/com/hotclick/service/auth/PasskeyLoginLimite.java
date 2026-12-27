package com.hotclick.service.auth;

import com.hotclick.security.RateLimiter;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Tope por correo para pedir el reto de la llave de seguridad en el login (público). Cuenta por el texto que manda
 * quien llama, exista o no la cuenta, así que el 429 no revela nada de ella. El tope por IP está en
 * {@code RateLimitingFilter}. La llave del contador lleva solo el hash del correo.
 */
@Component
public class PasskeyLoginLimite {

    static final int MAX_POR_CORREO = 5;
    static final int VENTANA_CORREO_SEG = 300;
    static final int MAX_LARGO_CORREO = 150;

    private final RateLimiter rateLimiter;

    public PasskeyLoginLimite(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    /** Correo sin espacios y en minúsculas; null si no parece un correo (vacío, sin arroba o demasiado largo). */
    public static String normalizar(String correo) {
        if (correo == null) return null;
        String c = correo.trim().toLowerCase(Locale.ROOT);
        return c.isEmpty() || c.length() > MAX_LARGO_CORREO || !c.contains("@") ? null : c;
    }

    /** true si este correo todavía tiene cupo para pedir otro reto en la ventana. */
    public boolean permitido(String correoNormalizado) {
        return rateLimiter.tryAcquire("webauthn:login-start:correo:" + hash(correoNormalizado),
            MAX_POR_CORREO, VENTANA_CORREO_SEG);
    }

    static String hash(String correo) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(correo.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
