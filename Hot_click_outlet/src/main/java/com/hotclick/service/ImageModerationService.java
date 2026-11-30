package com.hotclick.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Moderación automática de imágenes: APAGADA a propósito (fail-open).
 *
 * <p>No hay proveedor de moderación conectado (se retiró AWS Rekognition). Toda imagen pasa como segura y eso
 * es una decisión explícita de configuración, no un error: se registra una sola vez al arrancar.
 * La defensa primaria son los magic bytes y el tipo permitido en {@code SupabaseStorageService}, más la
 * revisión manual del administrador.
 *
 * <p>Los llamadores ({@code MarcaService}, {@code EmpresaPerfilService}, {@code TestimonioController},
 * {@code ProductoModerationFacade}) siguen usando esta clase: para enchufar otro proveedor basta con
 * implementar {@link #moderar(MultipartFile)} aquí, sin tocarlos.
 */
@Service
public class ImageModerationService {

    private static final Logger log = LoggerFactory.getLogger(ImageModerationService.class);

    /** Único valor soportado hoy: {@code none}. Cualquier otro se ignora (sigue sin moderar). */
    @Value("${hotclick.moderacion.imagenes.proveedor:none}")
    private String proveedor = "none";

    public record ModerationResult(boolean safe, String reason) {}

    @PostConstruct
    void avisarEstado() {
        if ("none".equalsIgnoreCase(proveedor == null ? "" : proveedor.trim())) {
            log.info("[Moderación] Moderación automática de imágenes desactivada por configuración "
                + "(hotclick.moderacion.imagenes.proveedor=none): las imágenes pasan sin análisis.");
        } else {
            log.warn("[Moderación] hotclick.moderacion.imagenes.proveedor='{}' no tiene implementación: "
                + "las imágenes pasan sin análisis.", proveedor);
        }
    }

    /** Siempre {@code safe=true} (moderación apagada, fail-open). */
    public ModerationResult moderar(MultipartFile file) {
        return new ModerationResult(true, null);
    }
}
