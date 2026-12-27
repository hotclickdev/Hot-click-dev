package com.hotclick.service.auth;

import com.hotclick.security.RateLimiter;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Topes para pedir el reto de la llave de seguridad en el login (público). Cuentan por el texto que manda quien
 * llama, exista o no la cuenta, así que el 429 no revela nada de ella. La llave del contador lleva solo el hash del
 * correo (y la IP ya reducida).
 *
 * <ul>
 *   <li>Por correo y por IP (5 / 300 s): quien escribe el correo de otra persona solo se agota su propio cupo, no el
 *       de la dueña de la cuenta, que entra desde otra IP.</li>
 *   <li>Global por correo (50 / 300 s): red de seguridad contra el mismo ataque repartido en muchas IPs. Cuenta solo
 *       los pedidos que pasaron el tope anterior, así una sola IP no lo agota. Es un tope alto a propósito: quien
 *       controle decenas de IPs todavía puede estorbar el login de una cuenta durante la ventana.</li>
 * </ul>
 * El tope por IP solo (sin correo) está en {@code RateLimitingFilter}.
 */
@Component
public class PasskeyLoginLimite {

    static final int MAX_POR_CORREO_E_IP = 5;
    static final int MAX_GLOBAL_POR_CORREO = 50;
    static final int VENTANA_SEG = 300;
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

    /**
     * true si este correo todavía tiene cupo, desde esta IP y en total, para pedir otro reto en la ventana.
     * {@code ipClave} es la IP del cliente ya reducida para llaves ({@code IpParaLlave.clave}, IPv6 a su /64).
     */
    public boolean permitido(String correoNormalizado, String ipClave) {
        String h = hash(correoNormalizado);
        if (!rateLimiter.tryAcquire("webauthn:login-start:correo-ip:" + h + ":" + ipClave,
                MAX_POR_CORREO_E_IP, VENTANA_SEG)) {
            return false;
        }
        return rateLimiter.tryAcquire("webauthn:login-start:correo-global:" + h, MAX_GLOBAL_POR_CORREO, VENTANA_SEG);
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
