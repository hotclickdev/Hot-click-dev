package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.SuscripcionEmprendedorRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Vínculo por cédula entre negocios para el beneficio Emprendedor (días gratis / mes de gracia una sola vez por
 * persona). Va aparte de {@link SuscripcionEmprendedorCobroTx} para que esa clase transaccional quede sin bucles.
 * Hace dos consultas agregadas (conteos) por negocio, nunca una por cédula. Sin logs de cédulas.
 */
final class SuscripcionEmprendedorCedulas {

    /** Largo mínimo de una cédula normalizada para tomarla como vínculo. */
    private static final int MIN_LARGO = 5;

    private SuscripcionEmprendedorCedulas() {
    }

    /** true si otro negocio con la misma cédula (de la empresa o del propietario) ya usó el beneficio. */
    static boolean beneficioYaUsadoPorOtroNegocio(SuscripcionEmprendedorRepository repo, Empresa e) {
        Set<String> claves = new LinkedHashSet<>();
        agregarClaves(claves, e.getRucCedula());
        agregarClaves(claves, e.getCedulaFiscal());
        agregarClaves(claves, e.getCedulaJuridica());
        agregarTodas(claves, repo.identificacionesDeUsuarios(e.getId()));
        if (claves.isEmpty()) return false; // sin cédula no hay vínculo posible (correo y usuario son únicos por cuenta)
        LocalDateTime alta = e.getFechaAprobacion() != null ? e.getFechaAprobacion() : e.getFechaRegistro();
        if (alta == null) return false;
        return repo.otrosNegociosConCedulaConBeneficio(e.getId(), claves, alta) > 0
            || repo.otrosPropietariosConBeneficio(e.getId(), claves, alta) > 0;
    }

    private static void agregarTodas(Set<String> claves, Collection<String> valores) {
        if (valores == null) return;
        for (String valor : valores) agregarClaves(claves, valor);
    }

    /** Cédula sin guiones ni espacios (igual que la normalización de las consultas; mínimo 5 caracteres). */
    static void agregarClaves(Set<String> claves, String valor) {
        if (valor == null) return;
        String limpio = valor.replace("-", "").replace(" ", "");
        if (limpio.length() >= MIN_LARGO) claves.add(limpio);
    }
}
