package com.hotclick.config;

import com.hotclick.service.contenido.ContenidoFlag;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * El tope multipart de Spring/Tomcat es de 60 MB para poder subir el video del espacio de contenido, pero ninguna otra
 * ruta puede pasar de 30 MB como hasta ahora: este filtro responde 413 a un multipart de más de 30 MB (según su
 * {@code Content-Length}) en cualquier ruta que no sea la del video. La ruta del video solo sube a 60 MB con el
 * interruptor del contenido encendido.
 */
@Component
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
                && request.getContentLengthLong() > limiteDe(request)) {
            response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"success\":false,\"message\":\"El archivo es demasiado grande\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private long limiteDe(HttpServletRequest request) {
        boolean video = RUTA_VIDEO.equals(request.getRequestURI()) && flag.habilitado();
        return video ? LIMITE_VIDEO : LIMITE_GENERAL;
    }
}
