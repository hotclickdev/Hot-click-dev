package com.hotclick.security.config;

import org.springframework.security.web.header.HeaderWriter;

/**
 * Headers de seguridad HTTP (CSP, HSTS, etc.).
 * Extraído bit-idéntico de SecurityConfig — no cambia comportamiento.
 * Sin Meta Pixel (sin publicidad): no se permiten connect.facebook.net ni el píxel /tr. Solo queda
 * frame-src www.facebook.com para los videos de Facebook embebidos en la ficha.
 * ONVO: el SDK de suscripción (zoid) carga el script https://sdk.onvopay.com/sdk.js y renderiza
 * el iframe https://sdk.onvopay.com/sdk; las llamadas a la API ocurren dentro del iframe.
 * Imágenes: solo el bucket configurado ({@code aws.s3.public-url}, hoy OCI Object Storage); sin
 * comodín de amazonaws. Las pasarelas retiradas no tienen hosts en la CSP.
 * Clerk (ingreso con Google): con la protección contra bots activa, clerk-js carga el CAPTCHA de Cloudflare
 * (script + iframe de challenges.cloudflare.com) y los hosts de protección de Clerk (*.protect.clerk.com).
 * Sin ellos la CSP los bloquea y /sso-callback queda en «Verificando identidad…» para siempre.
 * Cámara: solo el propio origen, para el escáner de la caja; los iframes de terceros no la reciben.
 */
final class SecurityHeadersWriter {

    /** Único origen que necesita el SDK embebido de ONVO (script + iframe). */
    static final String ONVO_SDK_ORIGIN = "https://sdk.onvopay.com";

    private SecurityHeadersWriter() {}

    /**
     * La CSP compara la ruta de un origen así: sin barra final solo coincide ese recurso exacto; con barra final,
     * todo lo que cuelga de él. El bucket puede configurarse con ruta (p. ej. {@code https://host/bucket}), así
     * que se le agrega la barra para que las fotos no queden bloqueadas.
     */
    static String fuenteCsp(String url) {
        if (url == null || url.isBlank()) return "";
        String u = url.trim();
        int esquema = u.indexOf("://");
        int ruta = u.indexOf('/', esquema < 0 ? 0 : esquema + 3);
        return ruta < 0 || u.endsWith("/") ? u : u + "/";
    }

    static HeaderWriter create(String s3PublicUrl) {
        String bucket = fuenteCsp(s3PublicUrl);
        return (req, res) -> {
            res.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
            res.setHeader("Permissions-Policy", "camera=(self), microphone=(), geolocation=(self)");
            res.setHeader("Cross-Origin-Opener-Policy", "same-origin-allow-popups");
            if (res.containsHeader("Content-Security-Policy")) return;
            res.setHeader("Content-Security-Policy",
                "default-src 'self'; " +
                "script-src 'self' " + ONVO_SDK_ORIGIN + " https://*.clerk.accounts.dev https://clerk.hotclick.lat https://challenges.cloudflare.com https://*.protect.clerk.com https://www.googletagmanager.com https://www.google-analytics.com https://us-assets.i.posthog.com https://www.clarity.ms https://scripts.clarity.ms; " +
                "script-src-elem 'self' " + ONVO_SDK_ORIGIN + " https://*.clerk.accounts.dev https://clerk.hotclick.lat https://challenges.cloudflare.com https://*.protect.clerk.com https://www.googletagmanager.com https://www.google-analytics.com https://us-assets.i.posthog.com https://www.clarity.ms https://scripts.clarity.ms; " +
                "worker-src blob: 'self'; " +
                "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; " +
                "font-src 'self' https://fonts.gstatic.com; " +
                "img-src 'self' data: blob: " + bucket + " https://images.unsplash.com https://*.googleusercontent.com https://img.clerk.com https://avatars.githubusercontent.com https://i.ytimg.com https://tile.openstreetmap.org; " +
                "connect-src 'self' " + bucket + " https://*.clerk.accounts.dev https://clerk.hotclick.lat https://*.protect.clerk.com:* https://api.clerk.com https://clerk-telemetry.com https://www.google-analytics.com https://region1.google-analytics.com https://us.i.posthog.com https://us-assets.i.posthog.com https://*.ingest.us.sentry.io https://*.clarity.ms https://c.bing.com https://nominatim.openstreetmap.org; " +
                "frame-src " + ONVO_SDK_ORIGIN + " https://www.youtube.com https://www.youtube-nocookie.com https://www.tiktok.com https://www.instagram.com https://*.clerk.accounts.dev https://clerk.hotclick.lat https://challenges.cloudflare.com https://*.protect.clerk.com https://www.facebook.com https://www.openstreetmap.org; " +
                "frame-ancestors 'self'; " +
                // default-src no cubre el destino de los formularios. ONVO va porque su SDK corre en la página.
                "form-action 'self' " + ONVO_SDK_ORIGIN + "; " +
                "object-src 'none'; " +
                "base-uri 'self';"
            );
        };
    }
}
