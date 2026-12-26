package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** R2: cierre manual de las sesiones de administración al encender el 2FA obligatorio. Datos ficticios. */
@DisplayName("RevocarSesionesAdminService")
class RevocarSesionesAdminServiceTest {

    private final AdminDosPasosPolicy politica = new AdminDosPasosPolicy(); // apagada, como en producción
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final SesionesUsuarioService sesiones = mock(SesionesUsuarioService.class);
    private final RefreshTokenService refresh = mock(RefreshTokenService.class);
    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final RevocarSesionesAdminService service =
        new RevocarSesionesAdminService(politica, usuarios, sesiones, refresh, auditoria);

    private static Usuario cuenta(long id) {
        Usuario u = new Usuario();
        u.setId(id);
        return u;
    }

    @Test
    @DisplayName("apagada: 409 y no toca ninguna cuenta ni sesión")
    void apagadaNoHaceNada() {
        ResponseEntity<ResponseDTO> r = service.revocar(response);
        assertThat(r.getStatusCode().value()).isEqualTo(409);
        assertThat(r.getBody().getMessage()).isEqualTo(RevocarSesionesAdminService.MSG_APAGADO);
        verifyNoInteractions(usuarios, sesiones, refresh, auditoria);
    }

    @Test
    @DisplayName("encendida: corta cada cuenta ADMIN o staff, limpia la cookie y audita solo cantidades")
    void encendidaCortaTodas() {
        politica.activo = true;
        Usuario a = cuenta(1L);
        Usuario b = cuenta(2L);
        when(usuarios.findConAlgunRol(Set.of(Constants.ROL_ADMIN))).thenReturn(List.of(a, b));

        ResponseEntity<ResponseDTO> r = service.revocar(response);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody().getData()).isEqualTo(Map.of("cuentas", 2));
        verify(sesiones).cortarSesionesSoloMarca(a);
        verify(sesiones).cortarSesionesSoloMarca(b);
        verify(refresh).clearCookie(response);
        verify(auditoria).registrarAccionAdmin(eq(AuditoriaAdminRegistroService.SESIONES_ADMIN_REVOCADAS), eq("USUARIO"),
            isNull(), isNull(), eq("cuentas revocadas 2, fallidas 0"));
    }

    @Test
    @DisplayName("si una cuenta falla, las demás se cortan igual y la respuesta es 500 con las que faltan")
    void falloParcialSeInforma() {
        politica.activo = true;
        Usuario a = cuenta(1L);
        Usuario b = cuenta(2L);
        when(usuarios.findConAlgunRol(any())).thenReturn(List.of(a, b));
        doThrow(new IllegalStateException("bd")).when(sesiones).cortarSesionesSoloMarca(a);

        ResponseEntity<ResponseDTO> r = service.revocar(response);

        assertThat(r.getStatusCode().value()).isEqualTo(500);
        assertThat(r.getBody().getMessage()).contains("1 cuentas").doesNotContain("bd");
        verify(sesiones).cortarSesionesSoloMarca(b);
        verify(refresh, never()).clearCookie(any());
        verify(auditoria).registrarAccionAdmin(any(), any(), isNull(), isNull(), contains("fallidas 1"));
    }
}
