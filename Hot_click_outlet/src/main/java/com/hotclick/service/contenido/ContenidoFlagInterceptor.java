package com.hotclick.service.contenido;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Con el interruptor {@link ContenidoFlag} apagado, las rutas del espacio de contenido responden 404 y nada más. */
@Component
public class ContenidoFlagInterceptor implements HandlerInterceptor {

    private final ContenidoFlag flag;

    public ContenidoFlagInterceptor(ContenidoFlag flag) {
        this.flag = flag;
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws IOException {
        if (flag.habilitado()) return true;
        response.setStatus(HttpStatus.NOT_FOUND.value());
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"success\":false,\"message\":\"No encontrado\"}");
        return false;
    }
}
