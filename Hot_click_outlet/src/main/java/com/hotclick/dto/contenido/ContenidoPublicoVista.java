package com.hotclick.dto.contenido;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Contenido PUBLICADO de una tienda visible, tal como lo ve el comprador. Sin estado, motivo ni claves internas.
 *
 * @param videoUrl        enlace de YouTube, Instagram o TikTok (si lo hay)
 * @param videoArchivoUrl URL del video subido como archivo (si lo hay)
 */
public record ContenidoPublicoVista(
    Long id,
    String tipo,
    String titulo,
    String intro,
    List<String> pasos,
    List<String> imagenes,
    String videoUrl,
    String videoArchivoUrl,
    String posterUrl,
    long vistas,
    LocalDateTime publicadoEn,
    Tienda tienda,
    List<Producto> productos) {

    public record Tienda(String slug, String nombre, String logoUrl, String categoriaNegocio, String estiloTienda) {}

    public record Producto(Long id, String nombre, Integer precio, String imagenUrl) {}
}
