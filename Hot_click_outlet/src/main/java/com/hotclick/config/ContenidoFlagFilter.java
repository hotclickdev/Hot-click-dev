package com.hotclick.config;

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
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Con {@code hotclick.contenido.enabled} apagado, las rutas del espacio de contenido responden 404 ANTES de Spring
 * Security: un anónimo o un usuario sin permiso ve el mismo 404 que si el módulo no existiera (no hay 401 ni 403 que
 * delaten las rutas). {@link ContenidoFlagInterceptor} sigue como segunda barrera dentro de MVC.
 * Las rutas {@code /api/admin/contenido/**} se quedan fuera a propósito: como todo {@code /api/admin/**}, devuelven
 * 401/403 a quien no es ADMIN (la lista blanca de rutas admin lo exige) y 404 al ADMIN con el interruptor apagado.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
public class ContenidoFlagFilter extends OncePerRequestFilter {

    private static final List<String> RUTAS = List.of(
        "/api/vendedor/contenido", "/api/vendedor/contenido/**",
        "/api/public/contenido", "/api/public/contenido/**",
        "/api/tienda/*/contenido", "/api/tienda/*/contenido/**");
    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final ContenidoFlag flag;

    public ContenidoFlagFilter(ContenidoFlag flag) {
        this.flag = flag;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (flag.habilitado()) return true;
        String ruta = RutaCajero.normalizar(request);
        return ruta == null || RUTAS.stream().noneMatch(p -> MATCHER.match(p, ruta));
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
