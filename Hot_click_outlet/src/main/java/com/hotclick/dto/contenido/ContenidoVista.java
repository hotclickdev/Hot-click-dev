package com.hotclick.dto.contenido;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Contenido tal como lo ven su dueño (vendedor) y el admin: con estado y motivo.
 *
 * @param videoArchivoUrl URL pública del video subido; null mientras el video espera a un admin o si no hay archivo
 * @param videoClave      clave del archivo (para reenviarla al editar); null si no hay archivo
 * @param videoEnRevision true si el archivo espera la aprobación de un admin
 */
public record ContenidoVista(
    Long id,
    Long empresaId,
    String tipo,
    String titulo,
    String intro,
    List<String> pasos,
    List<String> imagenes,
    String videoUrl,
    String videoClave,
    String videoArchivoUrl,
    boolean videoEnRevision,
    String posterUrl,
    List<Long> productoIds,
    String estado,
    String motivo,
    long vistas,
    LocalDateTime publicadoEn,
    LocalDateTime creadoEn,
    LocalDateTime actualizadoEn) {}
