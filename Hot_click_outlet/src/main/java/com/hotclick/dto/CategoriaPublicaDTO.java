package com.hotclick.dto;

import java.util.List;

/** Cabecera de /categoria/{slug}: totales del catálogo público y los primeros negocios que venden en ella. */
public record CategoriaPublicaDTO(Long id, String slug, String nombre, String fotoUrl,
                                  long productos, long totalNegocios, List<NegocioCategoriaDTO> negocios) {
}
