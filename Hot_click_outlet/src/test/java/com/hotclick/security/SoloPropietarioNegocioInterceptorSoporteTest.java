package com.hotclick.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@DisplayName("SoloPropietarioNegocioInterceptor: soporte puede leer /api/sucursales")
class SoloPropietarioNegocioInterceptorSoporteTest {

    private final PropietarioGuard guard = mock(PropietarioGuard.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private final SoloPropietarioNegocioInterceptor interceptor =
        new SoloPropietarioNegocioInterceptor(guard, scope, new ObjectMapper());

    private MockHttpServletResponse llamar(String metodo, String ruta, boolean[] pasa) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        pasa[0] = interceptor.preHandle(new MockHttpServletRequest(metodo, ruta), res, new Object());
        return res;
    }

    private void soporte(boolean escribe) {
        when(scope.isAdminIT()).thenReturn(false);
        when(scope.isImpersonating()).thenReturn(true);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(guard.puedeEditarNegocio(7L)).thenReturn(escribe);
    }

    @Test
    @DisplayName("GET /api/sucursales impersonado pasa aunque sea modo lectura")
    void getSucursalesSoportePasa() throws Exception {
        soporte(false);
        for (String ruta : new String[] {"/api/sucursales", "/api/sucursales/"}) {
            boolean[] pasa = new boolean[1];
            MockHttpServletResponse res = llamar("GET", ruta, pasa);
            assertThat(pasa[0]).isTrue();
            assertThat(res.getStatus()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("POST /api/sucursales impersonado sin escritura → 403")
    void postSucursalesSoporteDenegado() throws Exception {
        soporte(false);
        boolean[] pasa = new boolean[1];
        MockHttpServletResponse res = llamar("POST", "/api/sucursales", pasa);
        assertThat(pasa[0]).isFalse();
        assertThat(res.getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("GET /api/admin/reset-confirmacion impersonado → 403")
    void getResetSoporteDenegado() throws Exception {
        soporte(false);
        boolean[] pasa = new boolean[1];
        MockHttpServletResponse res = llamar("GET", "/api/admin/reset-confirmacion", pasa);
        assertThat(pasa[0]).isFalse();
        assertThat(res.getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("HEAD /api/sucursales impersonado pasa; PUT y DELETE → 403")
    void headPasaYEscriturasDenegadas() throws Exception {
        soporte(false);
        boolean[] pasa = new boolean[1];
        MockHttpServletResponse res = llamar("HEAD", "/api/sucursales", pasa);
        assertThat(pasa[0]).isTrue();
        assertThat(res.getStatus()).isEqualTo(200);
        for (String metodo : new String[] {"PUT", "DELETE"}) {
            res = llamar(metodo, "/api/sucursales", pasa);
            assertThat(pasa[0]).isFalse();
            assertThat(res.getStatus()).isEqualTo(403);
        }
    }

    @Test
    @DisplayName("Subruta /api/sucursales/1 y traversal no cuentan como lectura → 403")
    void subrutaYTraversalDenegados() throws Exception {
        soporte(false);
        for (String ruta : new String[] {"/api/sucursales/1", "/api/sucursales/../admin/dashboard"}) {
            boolean[] pasa = new boolean[1];
            MockHttpServletResponse res = llamar("GET", ruta, pasa);
            assertThat(pasa[0]).isFalse();
            assertThat(res.getStatus()).isEqualTo(403);
        }
    }

    @Test
    @DisplayName("GET /api/sucursales como EDITOR/LECTOR → 403")
    void getSucursalesNoPropietarioDenegado() throws Exception {
        when(scope.isAdminIT()).thenReturn(false);
        when(scope.isImpersonating()).thenReturn(false);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(guard.puedeEditarNegocio(7L)).thenReturn(false);
        boolean[] pasa = new boolean[1];
        MockHttpServletResponse res = llamar("GET", "/api/sucursales", pasa);
        assertThat(pasa[0]).isFalse();
        assertThat(res.getStatus()).isEqualTo(403);
    }
}
