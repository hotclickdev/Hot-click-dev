package com.hotclick.controller;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.ImageModerationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * URL estable de una imagen que pasó por el filtro en modo activo.
 * Aprobada → redirige a la URL pública del bucket. Pendiente o rechazada → dibujo "en revisión" (D1: el producto
 * no se oculta, se muestra con esta imagen). Público y sin datos: el uuid es aleatorio.
 */
@RestController
@RequestMapping("/api/public/imagenes")
public class ImagenPublicaController {

    private static final Pattern UUID_RE = Pattern.compile("[0-9a-fA-F-]{36}");

    static final String SVG_EN_REVISION = """
        <svg xmlns="http://www.w3.org/2000/svg" width="400" height="400" viewBox="0 0 400 400">\
        <rect width="400" height="400" fill="#F1F3F5"/>\
        <circle cx="200" cy="170" r="44" fill="none" stroke="#9AA4AE" stroke-width="10"/>\
        <path d="M200 145v28l18 12" fill="none" stroke="#9AA4AE" stroke-width="10" stroke-linecap="round"/>\
        <text x="200" y="262" text-anchor="middle" font-family="sans-serif" font-size="24" fill="#5F6B76">Foto en revisión</text>\
        </svg>""";

    private final ImageModerationService moderacion;

    public ImagenPublicaController(ImageModerationService moderacion) {
        this.moderacion = moderacion;
    }

    @GetMapping("/{uuid}")
    public ResponseEntity<byte[]> ver(@PathVariable String uuid) {
        if (uuid == null || !UUID_RE.matcher(uuid).matches()) return ResponseEntity.notFound().build();
        var fila = moderacion.porUuid(uuid).orElse(null);
        if (fila == null) return ResponseEntity.notFound().build();
        if (ImagenModerada.APROBADA.equals(fila.getEstado()) && fila.getUrlPublica() != null
                && fila.getUrlPublica().startsWith("https://")) {
            return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(fila.getUrlPublica()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .build();
        }
        return ResponseEntity.ok()
            .contentType(MediaType.valueOf("image/svg+xml"))
            .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)))
            .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
            .body(SVG_EN_REVISION.getBytes(StandardCharsets.UTF_8));
    }
}
