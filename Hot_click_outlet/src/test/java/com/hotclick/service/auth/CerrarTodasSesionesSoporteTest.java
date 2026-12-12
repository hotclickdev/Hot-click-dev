package com.hotclick.service.auth;

import com.hotclick.security.CompanyScope;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SesionesUsuarioService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Una sesión de soporte («Ver como el negocio») no puede cerrar las sesiones del titular. */
class CerrarTodasSesionesSoporteTest {

    @Test
    void conTokenDeSoporteResponde403YNoTocaNada() {
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.isImpersonating()).thenReturn(true);
        AuthSupport auth = mock(AuthSupport.class);
        SesionesUsuarioService sesiones = mock(SesionesUsuarioService.class);
        RefreshTokenService refresh = mock(RefreshTokenService.class);
        CerrarTodasSesionesHandler h = new CerrarTodasSesionesHandler(auth, sesiones, refresh,
            mock(SecurityAuditService.class), scope);

        var r = h.cerrarTodas(new MockHttpServletRequest(), new MockHttpServletResponse());

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(auth, sesiones, refresh);
    }
}
