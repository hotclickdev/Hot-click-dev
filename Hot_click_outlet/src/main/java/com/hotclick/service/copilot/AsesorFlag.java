package com.hotclick.service.copilot;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Interruptor del Asesor: {@code hotclick.asesor.habilitado} (env {@code HOTCLICK_ASESOR}, apagado por defecto).
 * Apagado, todo {@code /api/negocio/asesor/**} responde 404 ({@code AsesorFlagFilter}) y nada más cambia.
 */
@Component
public class AsesorFlag {

    @Value("${hotclick.asesor.habilitado:false}")
    boolean habilitado = false;

    public boolean habilitado() {
        return habilitado;
    }
}
