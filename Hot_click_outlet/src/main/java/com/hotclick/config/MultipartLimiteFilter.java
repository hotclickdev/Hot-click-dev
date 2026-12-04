package com.hotclick.config;

import com.hotclick.security.LimiteSubidaTicketFilter;
import com.hotclick.security.RutaCajero;
import com.hotclick.service.contenido.ContenidoFlag;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * El tope multipart de Spring/Tomcat es de 60 MB para poder subir el video del espacio de contenido, pero ninguna otra
 * ruta puede pasar de 30 MB como hasta ahora: este filtro responde 413 a un multipart de más de 30 MB en cualquier ruta
 * que no sea la del video, y también a uno de largo desconocido (Transfer-Encoding chunked o HTTP/2 sin
 * Content-Length), igual que {@link LimiteSubidaTicketFilter}: Tomcat parsea el cuerpo por su cuenta y no hay forma de
 * cortarlo a mitad. La ruta se normaliza (decode, sin {@code ;}, sin {@code ..}) para que {@code /api/x/../vendedor/...}
 * no cuele el tope de 60 MB. La ruta del video solo sube a 60 MB con el interruptor del contenido encendido.
 * Corre antes que Spring Security, con el mismo orden que el filtro de las fotos de tickets.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class MultipartLimiteFilter extends OncePerRequestFilter {

    static final long LIMITE_GENERAL = 30L * 1024 * 1024;
    static final long LIMITE_VIDEO = 60L * 1024 * 1024;
    static final String RUTA_VIDEO = "/api/vendedor/contenido/video";

    private final ContenidoFlag flag;

    public MultipartLimiteFilter(ContenidoFlag flag) {
        this.flag = flag;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String tipo = request.getContentType();
        if (tipo != null && tipo.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/")
                && LimiteSubidaTicketFilter.largo(request) > limiteDe(request)) {
            response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"success\":false,\"message\":\"El archivo es demasiado grande\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private long limiteDe(HttpServletRequest request) {
        boolean video = RUTA_VIDEO.equals(RutaCajero.normalizar(request)) && flag.habilitado();
        return video ? LIMITE_VIDEO : LIMITE_GENERAL;
    }
}
