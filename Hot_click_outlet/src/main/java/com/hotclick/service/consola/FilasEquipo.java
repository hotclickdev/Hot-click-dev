package com.hotclick.service.consola;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.security.CapacidadesEquipo;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Cálculos en memoria sobre las filas de equipo ya leídas: aquí no hay consultas. */
final class FilasEquipo {

    private FilasEquipo() {}

    /** Pasa a ADMIN de equipo a todo PROPIETARIO distinto de {@code nuevoId} y devuelve las filas cambiadas. */
    static List<MiembroEmpresa> degradarOtrosDuenos(List<MiembroEmpresa> activas, Long nuevoId) {
        List<MiembroEmpresa> otros = activas.stream()
            .filter(m -> CapacidadesEquipo.PROPIETARIO.equals(m.getRolEnEmpresa()))
            .filter(m -> !nuevoId.equals(m.getUsuario().getId()))
            .toList();
        otros.forEach(m -> m.setRolEnEmpresa(CapacidadesEquipo.ADMIN));
        return otros;
    }

    static List<Usuario> sinFila(List<Usuario> usuarios, List<MiembroEmpresa> filas) {
        Set<Long> conFila = filas.stream().map(m -> m.getUsuario().getId()).collect(Collectors.toSet());
        return usuarios.stream().filter(u -> !conFila.contains(u.getId())).toList();
    }

    static List<MiembroEmpresa> comoAdmin(List<Usuario> usuarios, Empresa empresa) {
        return usuarios.stream().map(u -> new MiembroEmpresa(u, empresa, CapacidadesEquipo.ADMIN)).toList();
    }
}
