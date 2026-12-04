package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.ImageModerationService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Lógica en memoria (sin base de datos): ¿qué fotos rechazadas siguen puestas en un producto? */
final class FotosRechazadas {

    private FotosRechazadas() {}

    /** ¿El producto todavía usa alguna de estas fotos? */
    static boolean alguna(List<ImagenModerada> fotos, Collection<String> urlsActuales) {
        for (ImagenModerada f : fotos) {
            if (usa(f, urlsActuales)) return true;
        }
        return false;
    }

    /** Ids de las fotos que el producto ya no usa (sus ocultamientos se pueden cerrar). */
    static List<Long> sinUsar(List<ImagenModerada> fotos, Collection<String> urlsActuales) {
        List<Long> ids = new ArrayList<>();
        for (ImagenModerada f : fotos) {
            if (!usa(f, urlsActuales)) ids.add(f.getId());
        }
        return ids;
    }

    /** La foto se reconoce por su URL pública o por la URL "en revisión" del filtro (relativa o absoluta). */
    static boolean usa(ImagenModerada foto, Collection<String> urlsActuales) {
        if (foto == null || urlsActuales == null || urlsActuales.isEmpty()) return false;
        String ruta = rutaRevision(foto);
        for (String u : urlsActuales) {
            if (u != null && (Objects.equals(u, foto.getUrlPublica()) || u.endsWith(ruta))) return true;
        }
        return false;
    }

    static String rutaRevision(ImagenModerada foto) {
        return ImageModerationService.RUTA_PUBLICA + foto.getUuid();
    }
}
