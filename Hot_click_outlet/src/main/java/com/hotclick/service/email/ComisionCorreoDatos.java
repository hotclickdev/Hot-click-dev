package com.hotclick.service.email;

import com.hotclick.model.Empresa;

import java.math.BigDecimal;

/**
 * Datos del correo al negocio cuando un administrador resuelve la verificación de su inscripción en Hacienda: aprobada
 * (se quita el extra de la comisión) o rechazada (la comisión no cambia). Copiados dentro de la transacción.
 *
 * <p>No lleva cédula, nombre fiscal ni correo de facturación. {@code motivo} es el texto ya limpio que escribió el
 * administrador al rechazar.
 */
public record ComisionCorreoDatos(
        Long empresaId,
        String tienda,
        String correoNegocio,
        boolean aprobada,
        BigDecimal pctAntes,
        BigDecimal pctDespues,
        String motivo) {

    /** Copia los datos necesarios. Llamar dentro de la transacción. */
    public static ComisionCorreoDatos de(Empresa empresa, boolean aprobada, BigDecimal pctAntes, BigDecimal pctDespues, String motivo) {
        return new ComisionCorreoDatos(
            empresa.getId(),
            EntregaCorreoDatos.nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()),
            empresa.getCorreoEmpresa(),
            aprobada,
            pctAntes,
            pctDespues,
            motivo == null || motivo.isBlank() ? null : motivo.trim());
    }

    /** Solo hay algo que avisar si se aprobó y la comisión efectiva realmente bajó, o si se rechazó. */
    public boolean cambiaAlgo() {
        return !aprobada || (pctAntes != null && pctDespues != null && pctAntes.compareTo(pctDespues) != 0);
    }
}
