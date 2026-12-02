package com.hotclick.service.catalogo;

import com.hotclick.service.ImageModerationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class CatalogoImageRelocationService {

    private static final Logger log = LoggerFactory.getLogger(CatalogoImageRelocationService.class);
    private static final int MAX_IMAGEN_DESCARGA_BYTES = 8 * 1024 * 1024;

    @Value("${aws.s3.public-url:}")
    private String s3PublicUrl;

    private final ImageModerationService moderacion;
    private final CatalogoImportValidator validator;

    public CatalogoImageRelocationService(ImageModerationService moderacion,
                                          CatalogoImportValidator validator) {
        this.moderacion = moderacion;
        this.validator = validator;
    }

    public String reubicarImagenEnS3(String urlOrigen) {
        if (urlOrigen == null || urlOrigen.isBlank()) {
            return null;
        }
        if (!s3PublicUrl.isBlank() && urlOrigen.startsWith(s3PublicUrl)) {
            // Ya es de nuestro bucket: solo vale si el sistema la registró y el filtro la deja usar.
            String base = com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(s3PublicUrl) + "/";
            String clave = urlOrigen.startsWith(base) ? urlOrigen.substring(base.length()) : null;
            return clave != null && moderacion.clavePublicaUsable(clave) ? urlOrigen : null;
        }

        try {
            UrlExternaSegura.Respuesta resp = UrlExternaSegura.descargar(
                urlOrigen, MAX_IMAGEN_DESCARGA_BYTES, 30_000, "Mozilla/5.0 (compatible; HotClickBot/1.0)");
            byte[] bytes = resp.cuerpo();
            if (bytes.length == 0) {
                return null;
            }

            String contentType = resp.contentType();

            return moderacion.subirDescargada(bytes, urlOrigen, contentType, "productos/import", "IMPORT");
        } catch (Exception e) {
            log.warn("[import] no se pudo reubicar imagen {} en S3: {}", urlOrigen, e.getMessage());
            return null;
        }
    }
}
