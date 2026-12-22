package com.hotclick.service.envio.correos;

import org.springframework.stereotype.Component;

/**
 * Cliente por defecto mientras no haya API de rastreo de Correos de Costa Rica: no llama a nada y siempre responde
 * «sin datos». Con él, el cierre automático corre pero no cierra ningún pedido.
 */
@Component
public class CorreosSeguimientoNoIntegrado implements CorreosSeguimientoCliente {

    @Override
    public CorreosSeguimiento consultar(String numeroGuia) {
        return CorreosSeguimiento.sinDatos();
    }
}
