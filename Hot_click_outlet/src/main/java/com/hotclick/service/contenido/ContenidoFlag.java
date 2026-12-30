package com.hotclick.service.contenido;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Interruptor del espacio de contenido: {@code hotclick.contenido.enabled} (env {@code HOTCLICK_CONTENIDO}, apagado
 * por defecto). Apagado, todos los endpoints responden 404 ({@code ContenidoFlagInterceptor}) y nada más cambia.
 */
@Component
public class ContenidoFlag {

    @Value("${hotclick.contenido.enabled:false}")
    boolean habilitado = false;

    public boolean habilitado() {
        return habilitado;
    }
}
