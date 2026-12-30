package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AdminDosPasosPolicy — 2FA obligatorio para ADMIN (apagado por defecto)")
class AdminDosPasosPolicyTest {

    @Mock WebAuthnService webAuthnService;
    @Mock RefreshTokenService refreshTokenService;
    @Mock HttpServletResponse response;
    @InjectMocks AdminDosPasosPolicy policy;

    @Test
    @DisplayName("apagado por defecto: ADMIN sin 2FA no se ve afectado, no se corta nada y no se consulta nada")
    void apagadoPorDefecto() {
        assertThat(policy.activo).isFalse();
        Usuario admin = conRol(Constants.ROL_ADMIN);
        assertThat(policy.exigeSegundoFactor(admin)).isFalse();
        assertThat(policy.cortarSiExige(admin, response, "prueba")).isNull();
        verifyNoInteractions(webAuthnService, refreshTokenService, response);
    }

    @Test
    @DisplayName("encendido: ADMIN sin 2FA ni passkey → exige segundo factor")
    void encendidoAdminSinFactor() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    @Test
    @DisplayName("cortarSiExige: revoca la familia de refresh, limpia la cookie y responde 401")
    void cortarRevocaYLimpia() {
        policy.activo = true;
        Usuario admin = conRol(Constants.ROL_ADMIN);
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);

        ResponseEntity<ResponseDTO> corte = policy.cortarSiExige(admin, response, "prueba");

        assertThat(corte).isNotNull();
        assertThat(corte.getStatusCode().value()).isEqualTo(401);
        assertThat(corte.getBody().getMessage()).isEqualTo(AdminDosPasosPolicy.MSG_SESION);
        verify(refreshTokenService).revocarTodosDeUsuario(admin);
        verify(refreshTokenService).clearCookie(response);
    }

    @Test
    @DisplayName("encendido: ADMIN con 2FA activo cumple")
    void adminCon2faCumple() {
        policy.activo = true;
        Usuario u = conRol(Constants.ROL_ADMIN);
        u.addMethod(Constants.METODO_2FA_TOTP);
        assertThat(policy.exigeSegundoFactor(u)).isFalse();
        assertThat(policy.cortarSiExige(u, response, "prueba")).isNull();
        verifyNoInteractions(refreshTokenService);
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
    @DisplayName("gracia vigente (hoy inclusive) → no exige; vencida ayer → exige")
    void periodoDeGracia() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        policy.graciaHasta = LocalDate.now(Constants.ZONA_CR).toString();
        assertThat(policy.estadoGracia()).isEqualTo(AdminDosPasosPolicy.Gracia.VIGENTE);
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isFalse();
        policy.graciaHasta = LocalDate.now(Constants.ZONA_CR).minusDays(1).toString();
        assertThat(policy.estadoGracia()).isEqualTo(AdminDosPasosPolicy.Gracia.VENCIDA);
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    @Test
    @DisplayName("gracia vacía → sin gracia: exige desde ya")
    void graciaVacia() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        policy.graciaHasta = "  ";
        assertThat(policy.estadoGracia()).isEqualTo(AdminDosPasosPolicy.Gracia.SIN_GRACIA);
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
    }

    @Test
    @DisplayName("gracia mal escrita → INVALIDA, se ignora (exige), sin romper")
    void graciaInvalida() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        policy.graciaHasta = "31/12/2026";
        assertThat(policy.estadoGracia()).isEqualTo(AdminDosPasosPolicy.Gracia.INVALIDA);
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

    @Test
    @DisplayName("excepciones: solo 1 a 18 dígitos; lo inválido se ignora sin desbordar ni romper")
    void excepcionesParseoSeguro() {
        policy.activo = true;
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(false);
        // 19 dígitos (desborda Long), negativo, con signo, hexadecimal y texto: todo se ignora.
        policy.excepciones = "9999999999999999999,-5,+5,0x5,5abc, ,";
        assertThat(policy.exigeSegundoFactor(conRol(Constants.ROL_ADMIN))).isTrue();
        assertThat(policy.describirEstado()).contains("excepciones: 0 (5 entradas inválidas ignoradas)");
    }

    @Test
    @DisplayName("línea de arranque: estado efectivo sin ids ni valores de configuración")
    void estadoAlArrancarSinValores() {
        policy.activo = true;
        policy.graciaHasta = LocalDate.now(Constants.ZONA_CR).minusDays(1).toString();
        policy.excepciones = "424242,secreto-raro";
        String estado = policy.describirEstado();
        assertThat(estado).isEqualTo(
            "2FA obligatorio ADMIN: ENCENDIDO; gracia: VENCIDA; excepciones: 1 (1 entradas inválidas ignoradas)");
        assertThat(estado).doesNotContain("424242").doesNotContain("secreto-raro").doesNotContain(policy.graciaHasta);

        AdminDosPasosPolicy apagada = new AdminDosPasosPolicy();
        assertThat(apagada.describirEstado()).isEqualTo("2FA obligatorio ADMIN: APAGADO; gracia: SIN_GRACIA; excepciones: 0");
    }

    @Test
    @DisplayName("fase 2: solo el código por correo no cumple y puede enrolar la app; 2FA antiguo sin métodos cuenta como app")
    void soloCorreoNoCumple() {
        policy.activo = true;
        Usuario correo = conRol(Constants.ROL_ADMIN);
        correo.addMethod(Constants.METODO_2FA_EMAIL_OTP);
        assertThat(policy.exigeSegundoFactor(correo)).isTrue();
        assertThat(policy.puedeEnrolarAppSobreCorreo(correo)).isTrue();

        Usuario ambos = conRol(Constants.ROL_ADMIN);
        ambos.addMethod(Constants.METODO_2FA_EMAIL_OTP);
        ambos.addMethod(Constants.METODO_2FA_TOTP);
        assertThat(policy.exigeSegundoFactor(ambos)).isFalse();
        assertThat(policy.puedeEnrolarAppSobreCorreo(ambos)).isFalse();

        Usuario antiguo = conRol(Constants.ROL_ADMIN);
        antiguo.setTwoFactorEnabled(true);
        assertThat(policy.exigeSegundoFactor(antiguo)).isFalse();

        policy.activo = false;
        assertThat(policy.puedeEnrolarAppSobreCorreo(correo)).isFalse();
    }

    @Test
    @DisplayName("H2: passkey + correo no puede enrolar app sobre el correo; correoNoBasta solo con política exigible")
    void passkeyMasCorreoNoEnrolaYCorreoNoBasta() {
        policy.activo = true;
        Usuario u = conRol(Constants.ROL_ADMIN);
        u.addMethod(Constants.METODO_2FA_EMAIL_OTP);
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(true);
        assertThat(policy.puedeEnrolarAppSobreCorreo(u)).isFalse();
        assertThat(policy.correoNoBasta(u)).isTrue();
        policy.graciaHasta = LocalDate.now(Constants.ZONA_CR).plusDays(2).toString();
        assertThat(policy.correoNoBasta(u)).isFalse();
        policy.graciaHasta = "";
        policy.activo = false;
        assertThat(policy.correoNoBasta(u)).isFalse();
    }

    @Test
    @DisplayName("aviso de gracia: solo encendida, vigente y para un ADMIN que no cumple ni está exceptuado")
    void avisoDeGracia() {
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        Usuario admin = conRol(Constants.ROL_ADMIN);
        policy.graciaHasta = hoy.plusDays(7).toString();
        assertThat(policy.avisoDeGracia(admin)).isEmpty(); // apagada

        policy.activo = true;
        assertThat(policy.avisoDeGracia(admin)).contains(hoy.plusDays(7));
        assertThat(policy.avisoDeGracia(conRol(Constants.ROL_EMPRENDEDOR))).isEmpty();
        Usuario conApp = conRol(Constants.ROL_ADMIN);
        conApp.addMethod(Constants.METODO_2FA_TOTP);
        assertThat(policy.avisoDeGracia(conApp)).isEmpty();

        policy.excepciones = "5";
        assertThat(policy.avisoDeGracia(admin)).isEmpty();
        policy.excepciones = "";
        policy.graciaHasta = hoy.minusDays(1).toString();
        assertThat(policy.avisoDeGracia(admin)).isEmpty();
        policy.graciaHasta = "";
        assertThat(policy.avisoDeGracia(admin)).isEmpty();
    }

    @Test
    @DisplayName("quitar la app: impedido a un ADMIN sin passkey; permitido con passkey, a otros roles o apagada")
    void quitarApp() {
        Usuario admin = conRol(Constants.ROL_ADMIN);
        assertThat(policy.impideQuitarApp(admin)).isFalse();
        policy.activo = true;
        assertThat(policy.impideQuitarApp(admin)).isTrue();
        assertThat(policy.impideQuitarApp(conRol(Constants.ROL_EMPRENDEDOR))).isFalse();
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(true);
        assertThat(policy.impideQuitarApp(admin)).isFalse();
    }

    @Test
    @DisplayName("H3 y R1: código al enrolar y bloqueo por passkey solo encendida y para ADMIN; apagada no consulta nada")
    void enrolarAppAdmin() {
        Usuario admin = conRol(Constants.ROL_ADMIN);
        assertThat(policy.exigeCodigoCorreoAlEnrolar(admin)).isFalse();
        assertThat(policy.passkeyImpideEnrolarApp(admin)).isFalse();
        verifyNoInteractions(webAuthnService);

        policy.activo = true;
        assertThat(policy.exigeCodigoCorreoAlEnrolar(admin)).isTrue();
        assertThat(policy.exigeCodigoCorreoAlEnrolar(conRol(Constants.ROL_EMPRENDEDOR))).isFalse();
        assertThat(policy.passkeyImpideEnrolarApp(admin)).isFalse();
        when(webAuthnService.tieneCredenciales("admin@example.com")).thenReturn(true);
        assertThat(policy.passkeyImpideEnrolarApp(admin)).isTrue();
        assertThat(policy.passkeyImpideEnrolarApp(conRol(Constants.ROL_EMPRENDEDOR))).isFalse();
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
