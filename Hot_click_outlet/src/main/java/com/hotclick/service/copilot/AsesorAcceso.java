package com.hotclick.service.copilot;

import com.hotclick.security.CapacidadesEquipo;

import java.util.Set;

/**
 * Quién habla con el Asesor y qué puede ver. Se calcula SIEMPRE en el servidor ({@link AsesorAccesoResolver}),
 * en el hilo del request; nunca viene del cuerpo ni de la URL.
 *
 * @param rol rol de equipo real (PROPIETARIO, ADMIN, EDITOR, LECTOR, CAJERO)
 */
public record AsesorAcceso(Long empresaId, Long usuarioId, String rol, Set<String> capacidades) {

    public boolean puede(String capacidad) {
        return capacidades.contains(capacidad);
    }

    public boolean esDueno() {
        return CapacidadesEquipo.PROPIETARIO.equals(rol);
    }

    /** Cajero: solo ayuda de caja, sin cifras del negocio. */
    public boolean soloCaja() {
        return capacidades.equals(Set.of(CapacidadesEquipo.Capacidad.POS.id()));
    }
}
