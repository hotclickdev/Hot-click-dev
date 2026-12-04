package com.hotclick.service.moderacion;

import com.hotclick.repository.ImagenModeradaRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.SupabaseStorageService;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Re-moderación manual de las fotos de producto ya publicadas (las ~470 de antes del filtro).
 * Analiza hasta {@code limite} fotos que todavía no tienen fila. No borra fotos. Si una queda rechazada, en
 * modo activo el producto visible que la usa se oculta y se avisa ({@link ProductoOcultoPorFoto}); en sombra solo
 * se registra. El admin decide en la pestaña Imágenes. Se puede llamar muchas veces; retoma donde quedó.
 * Ver {@code scripts/remoderar-imagenes.sh}.
 */
@Service
public class RemoderacionImagenes {

    private final ImageModerationService moderacion;
    private final SupabaseStorageService storage;
    private final ImagenModeradaRepository repo;

    public RemoderacionImagenes(ImageModerationService moderacion, SupabaseStorageService storage,
                                ImagenModeradaRepository repo) {
        this.moderacion = moderacion;
        this.storage = storage;
        this.repo = repo;
    }

    public Map<String, Object> lote(int limite) {
        String prefijo = storage.prefijoUrlPublica();
        if (prefijo.isBlank()) throw new IllegalStateException("AWS_S3_PUBLIC_URL no está configurado");
        int tope = Math.clamp(limite, 1, 100);
        // Dos consultas en total: las URLs candidatas y las claves ya registradas.
        List<String> urls = repo.urlsDeProductosConPrefijo(prefijo + "/");
        Set<String> registradas = repo.clavesPublicasRegistradas();
        Map<String, String> pendientes = new LinkedHashMap<>();
        for (String url : urls) {
            String clave = storage.claveDeUrlPublica(url);
            if (clave != null && !registradas.contains(clave)) pendientes.putIfAbsent(clave, url);
        }
        int procesadas = 0;
        int fallidas = 0;
        int intentadas = 0;
        for (Map.Entry<String, String> e : pendientes.entrySet()) {
            if (intentadas >= tope) break;
            intentadas++;
            if (moderacion.remoderarUna(e.getValue(), e.getKey())) procesadas++;
            else fallidas++;
        }
        int restantes = pendientes.size() - intentadas;
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("procesadas", procesadas);
        r.put("fallidas", fallidas);
        r.put("restantes", restantes);
        r.put("conteos", moderacion.conteos());
        return r;
    }
}
