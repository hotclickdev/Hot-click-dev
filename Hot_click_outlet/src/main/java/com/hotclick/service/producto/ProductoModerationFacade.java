package com.hotclick.service.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.TextModerationService;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProductoModerationFacade {

    private final ImageModerationService imageModerationService;
    private final TextModerationService textModerationService;

    public ProductoModerationFacade(ImageModerationService imageModerationService,
                                    TextModerationService textModerationService) {
        this.imageModerationService = imageModerationService;
        this.textModerationService = textModerationService;
    }

    public boolean isTextoPermitido(ProductoRequestDTO dto) {
        var textMod = textModerationService.moderar(
            dto.getNombreProducto(), dto.getDescripcionCorta(),
            dto.getTituloProducto(), dto.getDescripcionLarga(),
            dto.getEspecificaciones(), dto.getComoUsar(), dto.getTags());
        return textMod.safe();
    }

    /** Sube la foto de producto pasando por el filtro de imágenes (ver ImageModerationService). */
    public String subirImagen(MultipartFile file) throws java.io.IOException {
        return subirImagen(file, null);
    }

    /** Foto grande y, si viene, su miniatura WebP en la misma subida y con el mismo filtro. */
    public String subirImagen(MultipartFile file, MultipartFile thumb) throws java.io.IOException {
        return imageModerationService.subirPublicaConMiniatura(file, thumb, "productos", "PRODUCTO");
    }
}
