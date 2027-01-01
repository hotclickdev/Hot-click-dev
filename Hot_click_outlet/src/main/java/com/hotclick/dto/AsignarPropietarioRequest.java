package com.hotclick.dto;

/** Nuevo dueño de un negocio: {@code usuarioId} (miembro del equipo) o {@code correo}; el motivo es obligatorio. */
public record AsignarPropietarioRequest(Long usuarioId, String correo, String nombre, String motivo) {}
