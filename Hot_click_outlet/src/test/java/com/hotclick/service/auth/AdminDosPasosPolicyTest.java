package com.hotclick.service.auth;

import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.service.WebAuthnService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AdminDosPasosPolicy — 2FA obligatorio para ADMIN (apagado por defecto)")
class AdminDosPasosPolicyTest {

    @Mock WebAuthnService webAuthnService;
    @InjectMocks AdminDosPasosPolicy policy;

    @Test
    @DisplayName("apagado por defecto: ADMIN sin 2FA no se ve afectado y no se consulta nada")
    void apagadoPorDefecto() {
        assertThat(policy.activo).isFalse();
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isFalse();
        verify(webAuthnService, never()).tieneCredenciales(anyString());
    }

    @Test
    @DisplayName("encendido: ADMIN sin 2FA ni passkey → exige segundo factor")
    void encendidoAdminSinFactor() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    @Test
    @DisplayName("encendido: ADMIN con 2FA activo cumple")
    void adminCon2faCumple() {
        policy.activo = true;
        Usuario u = conRol(Constants.ROL_ADMIN);
        u.addMethod(Constants.METODO_2FA_TOTP);
        assertThat(policy.exigeSegundoFactor(u)).isFalse();
    }

    @Test
    @DisplayName("encendido: ADMIN con passkey registrada cumple")
    void adminConPasskeyCumple() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(true);
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isFalse();
    }

    @Test
    @DisplayName("encendido: comprador y dueño de negocio no se ven afectados")
    void otrosRolesNoAfectados() {
        policy.activo = true;
        assertThat(policy.exigeSegundoFactor(conRol("USUARIO_FINAL"))).isFalse();
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_EMPRENDEDOR))).isFalse();
    }

    @Test
    @DisplayName("periodo de gracia vigente (hoy inclusive) → no exige; vencido → exige")
    void periodoDeGracia() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        policy.graciaHasta = LocalDate.now(Constants.ZONA_CR).toString();
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isFalse();
        policy.graciaHasta = LocalDate.now(Constants.ZONA_CR).minusDays(1).toString();
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    @Test
    @DisplayName("gracia mal escrita → se ignora (exige), sin romper")
    void graciaInvalida() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        policy.graciaHasta = "31/12/2026";
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    @Test
    @DisplayName("excepción de emergencia por id → no exige solo a esa cuenta")
    void excepcionDeEmergencia() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        policy.excepciones = " 99 , x, 5";
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isFalse();
        policy.excepciones = "99";
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    private static Usuario conRol(String nombreRol) {
        Usuario u = new Usuario();
        u.setId(5L);
        u.setCorreo("admin@example.com");
        Rol rol = new Rol();
        rol.setNombreRol(nombreRol);
        u.setRoles(List.of(rol));
        return u;
    }
}
