package com.hotclick.service.encargofoto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Interruptores de los encargos desde la foto. Los dos apagados por defecto. */
@Component
public class EncargoFotoConfig {

    /** Negocios que se pueden avisar por encargo. Fijo: no es configurable para que nunca sea un envío masivo. */
    public static final int MAX_NEGOCIOS = 3;

    private final boolean habilitado;
    private final boolean avisarNegocios;
    private final int topeDiarioAvisos;

    public EncargoFotoConfig(
            @Value("${hotclick.foto.encargos.enabled:false}") boolean habilitado,
            @Value("${hotclick.foto.encargos.avisar-negocios.enabled:false}") boolean avisarNegocios,
            @Value("${hotclick.foto.encargos.avisar-negocios.tope-diario:20}") int topeDiarioAvisos) {
        this.habilitado = habilitado;
        this.avisarNegocios = avisarNegocios;
        this.topeDiarioAvisos = topeDiarioAvisos;
    }

    public boolean habilitado() { return habilitado; }

    /** Avisar exige los dos interruptores. */
    public boolean avisarNegocios() { return habilitado && avisarNegocios; }

    public int topeDiarioAvisos() { return Math.max(0, topeDiarioAvisos); }
}
