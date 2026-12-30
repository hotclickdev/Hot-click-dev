package com.hotclick.service.email;

import com.hotclick.model.Empresa;

import java.time.LocalDate;

/**
 * Datos de los correos de plan al negocio (prueba terminada sin pago y tienda suspendida por impago), copiados dentro de
 * la transacción que cambió el estado. Solo textos: sin cédula, sin datos de tarjeta, sin datos del comprador.
 *
 * @param fecha para {@link Tipo#PRUEBA_TERMINADA} el último día de la prueba; para {@link Tipo#SUSPENDIDO_IMPAGO} el día
 *              en que se suspendió
 */
public record PlanCorreoDatos(
        Long empresaId,
        String tienda,
        String correoNegocio,
        Tipo tipo,
        LocalDate fecha,
        int diasGracia) {

    public enum Tipo { PRUEBA_TERMINADA, SUSPENDIDO_IMPAGO }

    /** Copia los datos necesarios. Llamar dentro de la transacción. */
    public static PlanCorreoDatos de(Empresa empresa, Tipo tipo, LocalDate fecha, int diasGracia) {
        return new PlanCorreoDatos(
            empresa.getId(),
            EntregaCorreoDatos.nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()),
            empresa.getCorreoEmpresa(),
            tipo,
            fecha,
            Math.max(0, diasGracia));
    }
}
