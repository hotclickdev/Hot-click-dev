package com.hotclick.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;

/**
 * QA 30-nov, B13: el sitio es en español de Costa Rica, así que toda respuesta sale con
 * {@code Content-Language: es-CR}.
 * <p>
 * Va junto con {@code spring.web.locale-resolver=fixed} ({@code es_CR}): las rutas SPA que hacen
 * {@code forward:/index.html} vuelven a fijar el locale al renderizar, y sin el resolver fijo
 * copiaban el {@code Accept-Language} del navegador (en-US). Las que devuelven
 * {@code ResponseEntity} no lo tocan y se quedan con este.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ContentLanguageFilter extends OncePerRequestFilter {

    static final Locale ES_CR = Locale.forLanguageTag("es-CR");

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        response.setLocale(ES_CR);
        chain.doFilter(request, response);
    }
}
