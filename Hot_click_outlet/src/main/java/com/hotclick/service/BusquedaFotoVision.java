package com.hotclick.service;

import com.hotclick.service.GoogleVisionService.VisionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Base64;

/**
 * Elige quién analiza la foto de la búsqueda ({@code hotclick.foto.busqueda.proveedor}): Claude por defecto.
 *
 * <p>Google recibe la foto solo si se elige como proveedor o si se enciende el respaldo. Tener su clave no alcanza:
 * esa misma clave la usa el filtro de imágenes, y sin este interruptor las fotos de los compradores saldrían también
 * hacia Google sin que nadie lo decidiera.
 */
@Service
public class BusquedaFotoVision {

    private static final Logger log = LoggerFactory.getLogger(BusquedaFotoVision.class);
    private static final String CLAUDE = "claude";
    private static final String GOOGLE = "google";

    private final ClaudeVisionService claude;
    private final GoogleVisionService google;
    private final boolean soloGoogle;
    private final boolean respaldoGoogle;

    public BusquedaFotoVision(ClaudeVisionService claude, GoogleVisionService google,
                              @Value("${hotclick.foto.busqueda.proveedor:claude}") String proveedor,
                              @Value("${hotclick.foto.busqueda.respaldo-google.enabled:false}") boolean respaldoGoogle) {
        this.claude = claude;
        this.google = google;
        this.respaldoGoogle = respaldoGoogle;
        String elegido = proveedor == null ? "" : proveedor.strip();
        this.soloGoogle = GOOGLE.equalsIgnoreCase(elegido);
        if (!soloGoogle && !CLAUDE.equalsIgnoreCase(elegido)) {
            log.warn("[foto-busqueda] hotclick.foto.busqueda.proveedor no es claude ni google: se usa claude");
        }
    }

    /** false si ningún proveedor habilitado tiene clave: la búsqueda por foto no puede encontrar nada. */
    public boolean estaConfigurada() {
        return soloGoogle ? google.estaConfigurada() : claude.estaConfigurada() || respaldoDisponible();
    }

    /** @throws IllegalArgumentException si la foto no se puede leer (no se intenta con otro proveedor). */
    public VisionResult analizar(byte[] foto) {
        if (soloGoogle) return conGoogle(foto);
        VisionResult resultado = claude.analizar(foto);
        boolean sinAnalisis = resultado.fallo || !claude.estaConfigurada();
        return sinAnalisis && respaldoDisponible() ? conGoogle(foto) : resultado;
    }

    private boolean respaldoDisponible() {
        return respaldoGoogle && google.estaConfigurada();
    }

    private VisionResult conGoogle(byte[] foto) {
        return google.analizar(Base64.getEncoder().encodeToString(foto));
    }
}
