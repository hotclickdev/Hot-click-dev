package com.hotclick.controller;

import com.hotclick.repository.PermisoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.service.auth.AuthSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Los endpoints de llave de seguridad toman el correo de la sesión autenticada (antes leían un atributo que nadie escribía: 500). */
@DisplayName("[WebAuthn] el correo sale de la sesión autenticada")
class WebAuthnCorreoDelPrincipalTest {

    @Test
    @DisplayName("GET /credentials responde 200 con el correo del principal")
    void listaCredencialesConElCorreoDelPrincipal() {
        WebAuthnService svc = mock(WebAuthnService.class);
        when(svc.tieneCredenciales("admin@correo.com")).thenReturn(false);
        WebAuthnController c = new WebAuthnController(svc, mock(UsuarioRepository.class), mock(JwtUtil.class),
            mock(RefreshTokenService.class), mock(PermisoRepository.class), mock(AuthSupport.class));
        var auth = new UsernamePasswordAuthenticationToken("admin@correo.com", null, List.of());

        var resp = c.listCredentials(auth);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).isEqualTo(Map.of("hasCredentials", false));
        verify(svc).tieneCredenciales("admin@correo.com");
    }
}
