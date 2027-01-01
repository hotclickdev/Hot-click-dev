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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(SecurityAuthorizationRulesMarcaSpaTest.Contexto.class)
@DisplayName("SPA /marca/{id}: la página carga sin sesión con 200; la API de marcas ya era pública")
class SecurityAuthorizationRulesMarcaSpaTest {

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

    @ParameterizedTest(name = "{0} sin sesión -> 200")
    @ValueSource(strings = {"/marca/1", "/marca/42"})
    void paginaDeMarcaPublicaConOk(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept("text/html")).andExpect(status().isOk());
    }

    /** Con el interruptor apagado (valor por defecto) responde 404, no 401: la página carga sin sesión. */
    @ParameterizedTest(name = "{0} sin sesión -> 404 con las ocasiones apagadas")
    @ValueSource(strings = {"/ocasion/navidad"})
    void paginaDeOcasionNoPideSesion(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept("text/html")).andExpect(status().isNotFound());
    }

    @ParameterizedTest(name = "{0} no es una marca válida: nunca 200")
    @ValueSource(strings = {"/marca/abc", "/marca/1/otra"})
    void rutasQueNoSonDeMarcaNoSirvenLaSpa(String ruta) throws Exception {
        int estado = mockMvc.perform(get(ruta).accept("text/html")).andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(estado).isNotEqualTo(200);
    }
}
