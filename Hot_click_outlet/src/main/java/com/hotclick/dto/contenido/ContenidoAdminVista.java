package com.hotclick.dto.contenido;

/**
 * Contenido en la cola del admin. {@code videoRevisionUrl} y {@code posterRevisionUrl} son URLs firmadas de vida
 * corta (15 minutos) para ver un video que todavía está en el bucket privado; null si no aplica.
 */
public record ContenidoAdminVista(ContenidoVista contenido, String videoRevisionUrl, String posterRevisionUrl) {}
