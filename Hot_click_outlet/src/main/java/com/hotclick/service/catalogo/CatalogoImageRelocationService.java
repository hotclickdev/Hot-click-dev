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
    private final PaginasPdfPendientes paginasPdf;

    public CatalogoImageRelocationService(ImageModerationService moderacion,
                                          CatalogoImportValidator validator,
                                          PaginasPdfPendientes paginasPdf) {
        this.moderacion = moderacion;
        this.validator = validator;
        this.paginasPdf = paginasPdf;
    }

    public String reubicarImagenEnS3(String urlOrigen) {
        if (urlOrigen == null || urlOrigen.isBlank()) {
            return null;
        }
        if (PaginasPdfPendientes.esReferencia(urlOrigen)) {
            // Hallazgo 11: la página del PDF se publica recién ahora que el vendedor confirmó, y pasa por el filtro.
            return paginasPdf.publicar(urlOrigen, this::subirPaginaPdf);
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

    private String subirPaginaPdf(byte[] jpg) {
        try {
            return moderacion.subirBytes(jpg, "jpg", "productos/pdf-import", "PDF");
        } catch (Exception e) {
            log.warn("[import-pdf] no se pudo publicar la página confirmada: {}", e.getClass().getSimpleName());
            return null;
        }
    }
}
