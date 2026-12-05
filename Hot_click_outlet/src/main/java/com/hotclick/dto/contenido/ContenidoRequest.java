package com.hotclick.dto.contenido;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Cuerpo para crear o editar un contenido. A propósito NO trae negocio, estado, motivo ni vistas: el negocio sale del
 * token y el estado lo decide el servidor (anti mass-assignment).
 *
 * @param tipo        DETRAS, CONSEJO, USO o HISTORIA
 * @param imagenes    URLs que devolvió {@code POST /api/vendedor/contenido/imagen} (hasta 5)
 * @param videoUrl    enlace de YouTube, Instagram o TikTok (excluyente con {@code videoClave})
 * @param videoClave  clave que devolvió {@code POST /api/vendedor/contenido/video} (excluyente con {@code videoUrl})
 * @param productoIds hasta 3 productos del mismo negocio
 */
public record ContenidoRequest(
    @NotBlank @Size(max = 20) String tipo,
    @NotBlank @Size(max = 80) String titulo,
    @Size(max = 600) String intro,
    @Size(max = 8) List<@NotNull @Size(max = 140) String> pasos,
    @Size(max = 5) List<@NotBlank @Size(max = 500) String> imagenes,
    @Size(max = 500) String videoUrl,
    @Size(max = 300) String videoClave,
    @Size(max = 3) List<@NotNull Long> productoIds) {}
