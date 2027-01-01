package com.hotclick.config;

import com.hotclick.security.RutaCajero;
import com.hotclick.service.copilot.AsesorFlag;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Con {@code hotclick.asesor.habilitado} apagado, {@code /api/negocio/asesor/**} responde 404 ANTES de Spring
 * Security: un anónimo o un usuario sin permiso ve el mismo 404 que si el módulo no existiera.
 * {@code AsesorController} repite la comprobación como segunda barrera.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class AsesorFlagFilter extends OncePerRequestFilter {

    private static final String[] RUTAS = {"/api/negocio/asesor", "/api/negocio/asesor/**"};
    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final AsesorFlag flag;

    public AsesorFlagFilter(AsesorFlag flag) {
        this.flag = flag;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (flag.habilitado()) return true;
        String ruta = RutaCajero.normalizar(request);
        if (ruta == null) return true; // ruta rara con «..»: la rechazan las otras guardas, no esta
        for (String p : RUTAS) if (MATCHER.match(p, ruta)) return false;
        return true;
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
