package com.hotclick.service.moderacion;

import com.hotclick.service.ImageModerationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Cierra el hueco de las URLs externas: una URL de imagen guardada en un producto o en el blog solo puede ser
 * una foto subida a HotClick (bucket público) o la URL de una foto en revisión del filtro. Así nadie se salta
 * el filtro pegando un link de otro sitio.
 *
 * <p>Una URL vieja que ya estaba guardada se acepta tal cual (editar un producto antiguo no se rompe).
 * Un ADMIN de plataforma (el mismo rol que revisa la cola, decisión D3) puede guardar una URL https externa:
 * lo usan flujos de admin como el catálogo maestro o los paquetes de inventario.
 */
@Component
public class ImagenUrlPermitida {

    static final String MENSAJE = "La imagen debe subirse a HotClick (no se aceptan enlaces de otros sitios)";
    private static final Pattern EN_REVISION = Pattern.compile(
        Pattern.quote(ImageModerationService.RUTA_PUBLICA) + "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    @Value("${aws.s3.public-url:}")
    String publicUrl;

    public ImagenUrlPermitida() {}

    public ImagenUrlPermitida(String publicUrl) {
        this.publicUrl = publicUrl;
    }

    /** Valida y devuelve la URL recortada. Null o vacío pasan (quitar la imagen es válido). */
    public String validar(String url, String actual) {
        return validar(url, actual == null ? List.of() : List.of(actual));
    }

    public String validar(String url, Collection<String> yaGuardadas) {
        if (url == null || url.isBlank()) return url;
        String u = url.trim();
        if (yaGuardadas != null && yaGuardadas.contains(u)) return u;
        if (esPermitida(u)) return u;
        if (actorEsAdmin() && u.startsWith("https://") && !u.contains("@") && !u.contains("\\")) return u;
        throw new IllegalArgumentException(MENSAJE);
    }

    boolean actorEsAdmin() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    public boolean esPermitida(String u) {
        if (u == null) return false;
        if (u.contains("..") || u.contains("\\") || u.contains("@")) return false;
        if (EN_REVISION.matcher(u).matches()) return true;
        String base = publicUrl == null ? "" : com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(publicUrl.trim());
        return !base.isEmpty() && base.startsWith("https://") && u.startsWith(base + "/") && u.length() > base.length() + 1;
    }
}
