package com.hotclick.config;

import com.hotclick.security.RutaCajero;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Con {@code hotclick.tienda.apariencia.enabled} apagado, las escrituras de {@code /api/empresa/apariencia} responden
 * 404 antes de Spring Security y de leer el cuerpo: sin sesión, sin permiso o con un cuerpo inválido se ve lo mismo que
 * si no existieran (mismo criterio que {@link ContenidoFlagFilter}). El GET sigue: el controlador lo devuelve vacío.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
public class AparienciaFlagFilter extends OncePerRequestFilter {

    private static final String RUTA = "/api/empresa/apariencia";
    private static final Set<String> LECTURAS = Set.of("GET", "HEAD", "OPTIONS");

    private final boolean habilitada;

    public AparienciaFlagFilter(@Value("${hotclick.tienda.apariencia.enabled:false}") boolean habilitada) {
        this.habilitada = habilitada;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (habilitada || LECTURAS.contains(request.getMethod())) return true;
        String ruta = RutaCajero.normalizar(request);
        return ruta == null || !(ruta.equals(RUTA) || ruta.startsWith(RUTA + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setStatus(HttpStatus.NOT_FOUND.value());
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"success\":false,\"message\":\"No encontrado\"}");
    }
}
