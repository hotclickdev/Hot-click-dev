package com.hotclick.service.storage;

import com.hotclick.service.SupabaseStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Guarda la miniatura WebP (lado máx. ~480 px) que genera el navegador junto a una foto de producto ya publicada,
 * con la convención {@code productos/<uuid>.webp} → {@code productos/<uuid>_t.webp}. No hay columna en la base de
 * datos: el front deriva la URL de la miniatura de la URL grande y, si no existe (fotos antiguas), usa la grande.
 *
 * <p>Controles: solo para una foto grande que ya está en NUESTRO bucket público (por lo tanto ya pasó el filtro de
 * imágenes; una foto en cuarentena no tiene miniatura), la miniatura debe ser un WebP estático válido y pequeño
 * ({@link WebpInspector}) y debe parecerse a la foto grande ({@link ParecidoImagen}): así no sirve para publicar otra
 * imagen sin moderar. Es idempotente: si la miniatura ya existe no se sobrescribe.
 */
@Service
public class MiniaturaImagenService {

    private static final Logger log = LoggerFactory.getLogger(MiniaturaImagenService.class);

    static final int MAX_BYTES_MINIATURA = 150 * 1024;
    static final int MAX_LADO_MINIATURA = 640;
    private static final Pattern CLAVE_GRANDE =
        Pattern.compile("^productos/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.webp$");

    public static final String MSG_SIN_MINIATURA = "Esa foto no admite miniatura";
    public static final String MSG_NO_PARECE = "La miniatura no corresponde a la foto";

    private final SupabaseStorageService storage;

    public MiniaturaImagenService(SupabaseStorageService storage) {
        this.storage = storage;
    }

    /** @return URL pública de la miniatura (nueva o ya existente). */
    public String subir(String urlGrande, MultipartFile miniatura) throws IOException {
        String clave = storage.claveDeUrlPublica(urlGrande);
        if (clave == null || !CLAVE_GRANDE.matcher(clave).matches()) {
            throw new IllegalArgumentException(MSG_SIN_MINIATURA);
        }
        String claveMini = StorageUrlHelper.claveMiniatura(clave);
        String urlMini = storage.prefijoUrlPublica() + "/" + claveMini;
        if (miniatura == null || miniatura.isEmpty()) throw new IllegalArgumentException("La miniatura está vacía");
        if (miniatura.getSize() > MAX_BYTES_MINIATURA) throw new IllegalArgumentException("La miniatura es demasiado pesada");
        byte[] bytes = miniatura.getBytes();
        WebpInspector.Info info = WebpInspector.inspeccionar(bytes);
        if (info.animado()) throw new IllegalArgumentException("La miniatura no puede ser animada");
        if (Math.max(info.ancho(), info.alto()) > MAX_LADO_MINIATURA) {
            throw new IllegalArgumentException("La miniatura es demasiado grande");
        }
        if (storage.existePublico(claveMini)) return urlMini;

        byte[] limpia = WebpInspector.limpiar(bytes);
        byte[] grande = storage.leerPublico(clave);
        boolean parecidas;
        try {
            parecidas = StorageImageValidator.conPermisoDeDecodificacion(() -> {
                BufferedImage a = ImageIO.read(new ByteArrayInputStream(grande));
                BufferedImage b = ImageIO.read(new ByteArrayInputStream(limpia));
                return ParecidoImagen.parecidas(a, b);
            });
        } catch (com.hotclick.exception.ImagenOcupadaException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[miniatura] no se pudo comparar {}: {}", clave, e.getClass().getSimpleName());
            throw new IllegalArgumentException(StorageImageValidator.MSG_NO_PROCESABLE);
        } catch (OutOfMemoryError e) {
            throw new IllegalArgumentException(StorageImageValidator.MSG_NO_PROCESABLE);
        }
        if (!parecidas) throw new IllegalArgumentException(MSG_NO_PARECE);
        storage.subirMiniaturaPublica(limpia, claveMini);
        return urlMini;
    }
}
