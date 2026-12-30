package com.hotclick.security.config;

import com.hotclick.controller.SpaController;
import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoPublicoService;
import com.hotclick.service.producto.CategoriaPublicaService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA B-10: abrir o recargar {@code /caja} o {@code /caja/historial} daba 401 y pantalla en blanco (también en
 * producción), porque {@code /caja/**} no estaba entre las rutas de página del SPA permitidas ni en
 * {@link SpaController}. Navegando desde dentro de la app funcionaba porque el enrutador del navegador no le pide
 * {@code /caja} al servidor.
 *
 * <p>Prueba sin base de datos: aplica las reglas reales ({@link SecurityAuthorizationRules#configure()}) a un
 * {@link SpaController} real. Solo la <b>página</b> es pública; los datos del POS siguen en {@code /api/pos/**}
 * y exigen sesión.
 */
@SpringJUnitWebConfig(SecurityAuthorizationRulesCajaSpaTest.Contexto.class)
@DisplayName("SPA /caja: la página carga sin sesión (index.html); la API del POS sigue protegida (QA B-10)")
class SecurityAuthorizationRulesCajaSpaTest {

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

        // Controlador real de las páginas del SPA, con sus dependencias en mocks (no se usan en estas rutas).
        @Bean ProductoRepository productoRepository() { return mock(ProductoRepository.class); }
        @Bean BlogEntradaRepository blogEntradaRepository() { return mock(BlogEntradaRepository.class); }
        @Bean EmpresaRepository empresaRepository() { return mock(EmpresaRepository.class); }
        @Bean SpaSeoSupport spaSeoSupport() { return mock(SpaSeoSupport.class); }
        @Bean SeoPublicoService seoPublicoService() { return mock(SeoPublicoService.class); }
        @Bean CategoriaPublicaService categoriaPublicaService() { return mock(CategoriaPublicaService.class); }
        @Bean SpaController spaController() { return new SpaController(); }

        /** Sondas de la API del POS: si el filtro las dejara pasar, responderían 200. */
        @RestController
        static class SondaApiPos {
            @GetMapping("/api/pos/caja/activo")
            String activo() { return "ok"; }

            @GetMapping("/api/pos/caja/historial")
            String historial() { return "ok"; }
        }
    }

    @Autowired
    private WebApplicationContext contexto;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        // Cadena de filtros real de Spring Security delante del dispatcher, como en la aplicación.
        mockMvc = MockMvcBuilders.webAppContextSetup(contexto)
            .addFilters(contexto.getBean("springSecurityFilterChain", Filter.class))
            .build();
    }

    @ParameterizedTest(name = "{0} sin sesión → 200 y sirve index.html")
    @ValueSource(strings = {"/caja", "/caja/", "/caja/caja", "/caja/historial"})
    @DisplayName("Las rutas reales de la caja sirven el SPA sin sesión (recarga, marcador, sin service worker)")
    void paginasDeCajaServidasSinSesion(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept("text/html"))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
        // También sin Accept text/html (curl, prefetch) y con HEAD (curl -I).
        mockMvc.perform(get(ruta)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(head(ruta)).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} sin sesión → 401")
    @ValueSource(strings = {"/api/pos/caja/activo", "/api/pos/caja/historial"})
    @DisplayName("La API del POS sigue exigiendo sesión: solo la página es pública")
    void apiDelPosSigueProtegida(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept("text/html", "application/json")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ruta)).andExpect(status().isUnauthorized());
    }
}
