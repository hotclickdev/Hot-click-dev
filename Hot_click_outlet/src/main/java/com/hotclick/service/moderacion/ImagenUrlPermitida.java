package com.hotclick.service.moderacion;

import com.hotclick.service.ImageModerationService;
import com.hotclick.service.catalogo.CatalogoImageRelocationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Cierra el hueco de las URLs de imagen: una URL guardada en un producto, logo, portada, og:image, marca,
 * testimonio, paquete de inventario, convenio o el blog solo puede ser:
 * <ul>
 *   <li>una imagen del bucket público que <b>este sistema subió y registró</b> en el filtro
 *       ({@code hot_click_imagen_tb.clave_publica}) y que el filtro deja usar (en modo activo, APROBADA). Una URL
 *       del bucket que nadie registró (p. ej. subida por otra vía) se rechaza aunque tenga el prefijo correcto;</li>
 *   <li>la URL "en revisión" del filtro ({@code /api/public/imagenes/{uuid}}) de una fila existente y no rechazada.</li>
 * </ul>
 *
 * <p>Una URL vieja que ya estaba guardada en ese mismo campo se acepta tal cual (editar algo antiguo no se rompe).
 * Un ADMIN de plataforma puede pegar una URL https externa (catálogo maestro, paquetes de inventario, branding):
 * no se guarda el enlace, se descarga con {@code UrlExternaSegura} y pasa por la subida normal (re-codificación +
 * filtro). Si no se puede descargar, se rechaza. Nadie más puede guardar URLs externas.
 */
@Component
public class ImagenUrlPermitida {

    static final String MENSAJE = "La imagen debe subirse a HotClick (no se aceptan enlaces de otros sitios)";
    static final String MENSAJE_DESCARGA = "No se pudo traer la imagen de ese enlace. Subí el archivo directamente.";
    private static final Pattern EN_REVISION = Pattern.compile(
        Pattern.quote(ImageModerationService.RUTA_PUBLICA)
            + "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");

    @Value("${aws.s3.public-url:}")
    String publicUrl;

    private final ImageModerationService moderacion;
    private final CatalogoImageRelocationService reubicador;

    @Autowired
    public ImagenUrlPermitida(@Lazy ImageModerationService moderacion, @Lazy CatalogoImageRelocationService reubicador) {
        this.moderacion = moderacion;
        this.reubicador = reubicador;
    }

    public ImagenUrlPermitida(String publicUrl, ImageModerationService moderacion, CatalogoImageRelocationService reubicador) {
        this(moderacion, reubicador);
        this.publicUrl = publicUrl;
    }

    /** Valida y devuelve la URL a guardar. Null o vacío pasan (quitar la imagen es válido). */
    public String validar(String url, String actual) {
        return validar(url, actual == null ? List.of() : List.of(actual));
    }

    public String validar(String url, Collection<String> yaGuardadas) {
        if (url == null || url.isBlank()) return url;
        String u = url.trim();
        if (yaGuardadas != null && yaGuardadas.contains(u)) return u;
        if (esPermitida(u)) return u;
        if (actorEsAdmin() && esHttpsExterna(u)) return traerYModerar(u);
        throw new IllegalArgumentException(MENSAJE);
    }

    boolean actorEsAdmin() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /**
     * True solo para objetos que el propio sistema registró como subidos y moderados (ver la clase).
     * Fail-closed: sin servicio de moderación o sin prefijo del bucket configurado, nada absoluto pasa.
     */
    public boolean esPermitida(String u) {
        if (u == null || moderacion == null) return false;
        if (u.contains("..") || u.contains("\\") || u.contains("@") || u.contains("?") || u.contains("#")) return false;
        var revision = EN_REVISION.matcher(u);
        if (revision.matches()) return moderacion.enRevisionUsable(revision.group(1).toLowerCase(java.util.Locale.ROOT));
        String clave = claveDelBucket(u);
        return clave != null && moderacion.clavePublicaUsable(clave);
    }

    /** Clave del objeto si la URL está bajo el prefijo https del bucket público; null si no. */
    String claveDelBucket(String u) {
        String base = publicUrl == null ? "" : com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(publicUrl.trim());
        if (base.isEmpty() || !base.startsWith("https://") || !u.startsWith(base + "/")) return null;
        String clave = u.substring(base.length() + 1);
        return clave.isBlank() ? null : clave;
    }

    private boolean esHttpsExterna(String u) {
        return u.startsWith("https://") && !u.contains("@") && !u.contains("\\") && claveDelBucket(u) == null;
    }

    /** Descarga segura + subida normal (re-codificación y filtro). Devuelve nuestra URL, nunca la externa. */
    private String traerYModerar(String u) {
        String nueva = reubicador == null ? null : reubicador.reubicarImagenEnS3(u);
        if (nueva == null || nueva.isBlank() || nueva.equals(u)) throw new IllegalArgumentException(MENSAJE_DESCARGA);
        return nueva;
    }
}
