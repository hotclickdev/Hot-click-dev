package com.hotclick.service.envio.correos;

/**
 * Consulta el estado de una guía en Correos de Costa Rica. La única implementación en producción hoy es
 * {@link CorreosSeguimientoNoIntegrado}: HotClick no tiene acceso a una API de rastreo de Correos, así que el cierre
 * automático nunca encuentra evidencia y no cierra nada. Cuando exista la integración real, se reemplaza ese bean.
 *
 * <p>Contrato: no lanza por un error de red o de formato; devuelve {@link CorreosSeguimiento#sinDatos()}. Nunca
 * devuelve {@code null}.
 */
public interface CorreosSeguimientoCliente {

    CorreosSeguimiento consultar(String numeroGuia);
}
