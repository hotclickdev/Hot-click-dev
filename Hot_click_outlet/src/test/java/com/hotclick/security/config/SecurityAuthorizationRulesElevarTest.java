package com.hotclick.security.config;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Entrar como administrador desde comprador: las reglas reales ({@link SecurityAuthorizationRules#configure()})
 * dejan pasar {@code /api/auth/elevar/*} solo al rol de comprador. Anónimo da 401; ADMIN o EMPRENDEDOR dan 403;
 * una ruta no listada bajo {@code /elevar} queda en denyAll incluso para el comprador. Sin base de datos.
 */
@SpringJUnitWebConfig(SecurityAuthorizationRulesElevarTest.Contexto.class)
@DisplayName("/api/auth/elevar/*: solo el rol de comprador; el resto, denegado")
class SecurityAuthorizationRulesElevarTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    static class Contexto {
        @Bean
        SecurityFilterChain cadena(HttpSecurity http) throws Exception {
            http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(SecurityAuthorizationRules.configure())
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
            return http.build();
        }

        /** Sondas: si el filtro las dejara pasar, responderían 200. */
        @RestController
        @RequestMapping("/api/auth/elevar")
        static class Sondas {
            @PostMapping({"/iniciar", "/verificar", "/codigo-correo", "/totp/setup", "/totp/activar", "/otra-ruta"})
            String ok() { return "ok"; }
        }
    }

    @Autowired
    private WebApplicationContext contexto;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(contexto)
            .addFilters(contexto.getBean("springSecurityFilterChain", Filter.class))
            .build();
    }


    /** Sesión con un rol (sin spring-security-test): el contexto va en la sesión HTTP, donde la cadena real lo busca. */
    private static RequestPostProcessor user(String nombre, String rol) {
        return request -> {
            SecurityContext ctx = new SecurityContextImpl(new UsernamePasswordAuthenticationToken(
                nombre, "n/a", java.util.List.of(new SimpleGrantedAuthority("ROLE_" + rol))));
            request.getSession(true).setAttribute("SPRING_SECURITY_CONTEXT", ctx);
            return request;
        };
    }

    @ParameterizedTest(name = "{0} sin sesión → 401")
    @ValueSource(strings = {"/api/auth/elevar/iniciar", "/api/auth/elevar/verificar", "/api/auth/elevar/codigo-correo",
        "/api/auth/elevar/totp/setup", "/api/auth/elevar/totp/activar", "/api/auth/elevar/otra-ruta"})
    void anonimoRechazado(String ruta) throws Exception {
        mockMvc.perform(post(ruta)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0} con ROLE_ADMIN o EMPRENDEDOR → 403")
    @ValueSource(strings = {"/api/auth/elevar/iniciar", "/api/auth/elevar/verificar", "/api/auth/elevar/codigo-correo",
        "/api/auth/elevar/totp/setup", "/api/auth/elevar/totp/activar"})
    void otrosRolesRechazados(String ruta) throws Exception {
        mockMvc.perform(post(ruta).with(user("a", "ADMIN"))).andExpect(status().isForbidden());
        mockMvc.perform(post(ruta).with(user("e", "EMPRENDEDOR"))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0} con rol de comprador → pasa las reglas")
    @ValueSource(strings = {"/api/auth/elevar/iniciar", "/api/auth/elevar/verificar", "/api/auth/elevar/codigo-correo",
        "/api/auth/elevar/totp/setup", "/api/auth/elevar/totp/activar"})
    void compradorPasa(String ruta) throws Exception {
        mockMvc.perform(post(ruta).with(user("c", "USUARIO_FINAL"))).andExpect(status().isOk());
    }

    @org.junit.jupiter.api.Test
    @DisplayName("Una ruta no listada bajo /elevar queda denegada, también para el comprador")
    void rutaNoListadaDenyAll() throws Exception {
        mockMvc.perform(post("/api/auth/elevar/otra-ruta").with(user("c", "USUARIO_FINAL")))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/elevar/otra-ruta").with(user("a", "ADMIN")))
            .andExpect(status().isForbidden());
    }
}
