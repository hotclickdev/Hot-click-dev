package com.hotclick.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.request.WebRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Respuesta de configuración pública de solo lectura (igual para todos, sin datos de usuario):
 * Cache-Control público corto + ETag, para que el navegador o la CDN no repitan la petición
 * y una IP compartida (CGNAT móvil) no agote su cupo de lectura.
 */
public final class RespuestaPublicaCacheable {

    /** TTL corto: un cambio de configuración se ve en menos de este tiempo. */
    public static final Duration TTL = Duration.ofSeconds(30);

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    private RespuestaPublicaCacheable() {}

    public static <T> ResponseEntity<T> responder(WebRequest request, T cuerpo) {
        String etag = etag(cuerpo);
        if (etag != null && request.checkNotModified(etag)) {
            return ResponseEntity.status(304).eTag(etag)
                .cacheControl(CacheControl.maxAge(TTL).cachePublic()).build();
        }
        ResponseEntity.BodyBuilder b = ResponseEntity.ok().cacheControl(CacheControl.maxAge(TTL).cachePublic());
        if (etag != null) b.eTag(etag);
        return b.body(cuerpo);
    }

    private static String etag(Object cuerpo) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                .digest(JSON.writeValueAsString(cuerpo).getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(h, 0, 12) + "\"";
        } catch (Exception e) {
            return null; // sin ETag igual se sirve con Cache-Control
        }
    }
}
