package com.hotclick.service.contenido;

import com.hotclick.security.RateLimiter;
import org.springframework.stereotype.Component;

/**
 * Frecuencia de subidas por negocio: 5 videos cada 10 minutos y 30 fotos por minuto. Cada subida de video corre
 * ffmpeg y varias llamadas de visión, así que se cuenta el intento y no solo el éxito.
 */
@Component
public class ContenidoLimites {

    static final int VIDEOS_MAX = 5;
    static final int VIDEOS_VENTANA_SEGUNDOS = 600;
    static final int IMAGENES_MAX = 30;
    static final int IMAGENES_VENTANA_SEGUNDOS = 60;

    /** Se superó la frecuencia de subidas: responde 429. */
    public static class FrecuenciaExcedidaException extends RuntimeException {
        private final int reintentarSegundos;

        public FrecuenciaExcedidaException(String mensaje, int reintentarSegundos) {
            super(mensaje);
            this.reintentarSegundos = reintentarSegundos;
        }

        public int getReintentarSegundos() { return reintentarSegundos; }
    }

    private final RateLimiter rateLimiter;

    public ContenidoLimites(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    public void exigirVideo(Long empresaId) {
        if (!rateLimiter.tryAcquireEstricto("contenido:video:" + empresaId, VIDEOS_MAX, VIDEOS_VENTANA_SEGUNDOS)) {
            throw new FrecuenciaExcedidaException(
                "Subiste muchos videos seguidos. Esperá unos minutos antes de subir otro.", VIDEOS_VENTANA_SEGUNDOS);
        }
    }

    public void exigirImagen(Long empresaId) {
        if (!rateLimiter.tryAcquireEstricto("contenido:imagen:" + empresaId, IMAGENES_MAX, IMAGENES_VENTANA_SEGUNDOS)) {
            throw new FrecuenciaExcedidaException(
                "Subiste muchas fotos seguidas. Esperá un minuto antes de subir otra.", IMAGENES_VENTANA_SEGUNDOS);
        }
    }
}
