package com.hotclick.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.TokenRevocadoService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("JwtRequestFilter — una cuenta no activa no se autentica aunque el JWT sea válido")
class JwtRequestFilterEstadoTest {

    private JwtUtil jwtUtil;
    private UserDetailsService userDetailsService;
    private JwtRequestFilter filter;
    private SecurityAuditService auditService;
    private MiembroEmpresaRepository miembros;
    private final FilterChain chain = mock(FilterChain.class);

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        jwtUtil = mock(JwtUtil.class);
        userDetailsService = mock(UserDetailsService.class);
        TokenRevocadoService revocados = mock(TokenRevocadoService.class);
        Cache<String, UserDetails> cache = Caffeine.newBuilder().build();
        when(jwtUtil.extractUsername("jwt")).thenReturn("estado@test.cr");
        when(jwtUtil.validateToken("jwt", "estado@test.cr")).thenReturn(true);
        when(revocados.estaRevocado(any())).thenReturn(false);
        filter = new JwtRequestFilter();
        ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(filter, "userDetailsService", userDetailsService);
        auditService = mock(SecurityAuditService.class);
        ReflectionTestUtils.setField(filter, "auditService", auditService);
        ReflectionTestUtils.setField(filter, "userDetailsCache", cache);
        ReflectionTestUtils.setField(filter, "tokenRevocadoService", revocados);
        miembros = mock(MiembroEmpresaRepository.class);
        ReflectionTestUtils.setField(filter, "miembroEmpresaRepository", miembros);
        when(jwtUtil.extractEmpresaId("jwt")).thenReturn(9L);
        when(jwtUtil.extractUserId("jwt")).thenReturn(4L);
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private void pasarPorElFiltro() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/empresa/equipo");
        req.addHeader("Authorization", "Bearer jwt");
        filter.doFilter(req, new MockHttpServletResponse(), chain);
        verify(chain).doFilter(any(), any());
    }

    @Test
    @DisplayName("UserDetails deshabilitado (p. ej. ya cacheado) → sin autenticación")
    void userDetailsDeshabilitadoNoAutentica() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString()))
            .thenReturn(new User("estado@test.cr", "x", false, true, true, true, List.of()));
        pasarPorElFiltro();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("el loader rechaza la cuenta (DisabledException) → sin autenticación")
    void loaderRechazaNoAutentica() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString())).thenThrow(new DisabledException("Cuenta no activa"));
        pasarPorElFiltro();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("el loader rechaza la cuenta (caso real) → queda en la auditoría como UsuarioNoActivo")
    void loaderRechazaAuditaUsuarioNoActivo() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString())).thenThrow(new DisabledException("Cuenta no activa"));
        pasarPorElFiltro();
        verify(auditService).logTokenRejected(any(), any(), anyString(), org.mockito.ArgumentMatchers.eq("UsuarioNoActivo"));
    }

    @Test
    @DisplayName("control: cuenta activa con JWT válido → autenticada")
    void activoAutentica() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString()))
            .thenReturn(new User("estado@test.cr", "x", List.of()));
        pasarPorElFiltro();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    @DisplayName("el negocio del token es uno del que la persona ya salió → sin autenticación")
    void negocioDelQueSalioNoAutentica() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString()))
            .thenReturn(new User("estado@test.cr", "x", List.of()));
        when(miembros.salioDelNegocio(4L, 9L)).thenReturn(true);
        pasarPorElFiltro();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("si no se puede leer la membresía → sin autenticación")
    void falloAlLeerMembresiaNoAutentica() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString()))
            .thenReturn(new User("estado@test.cr", "x", List.of()));
        when(miembros.salioDelNegocio(4L, 9L))
            .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("bd"));
        pasarPorElFiltro();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("sesión de soporte: no depende de una membresía")
    void soporteNoMiraMembresia() throws Exception {
        when(userDetailsService.loadUserByUsername(anyString()))
            .thenReturn(new User("estado@test.cr", "x", List.of()));
        when(jwtUtil.isImpersonationToken("jwt")).thenReturn(true);
        when(jwtUtil.extractRol("jwt")).thenReturn("EMPRENDEDOR");
        pasarPorElFiltro();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        org.mockito.Mockito.verifyNoInteractions(miembros);
    }

    @Test
    @DisplayName("sesión de soporte: la auditoría de escritura anota la ruta enmascarada")
    void soporteAnotaLaRutaEnmascarada() throws Exception {
        var auditoria = mock(com.hotclick.service.AuditoriaAdminRegistroService.class);
        ReflectionTestUtils.setField(filter, "auditoriaAdminRegistroService", auditoria);
        when(userDetailsService.loadUserByUsername(anyString()))
            .thenReturn(new User("estado@test.cr", "x", List.of()));
        when(jwtUtil.isImpersonationToken("jwt")).thenReturn(true);
        String t = "AbCd" + "EfGhIjKlMnOpQrStUvWxYz012345";
        MockHttpServletRequest req = new MockHttpServletRequest("DELETE", "/api/pos/qr/" + t);
        req.addHeader("Authorization", "Bearer jwt");

        filter.doFilter(req, new MockHttpServletResponse(), chain);

        var ruta = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrarEscrituraImpersonacion(any(), any(), any(), org.mockito.ArgumentMatchers.eq("DELETE"),
            ruta.capture(), org.mockito.ArgumentMatchers.eq(403), anyString(), any(), any());
        assertThat(ruta.getValue()).isEqualTo("/api/pos/qr/AbCd…");
    }
}
