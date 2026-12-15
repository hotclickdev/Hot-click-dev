package com.hotclick.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.AuthResponse;
import com.hotclick.model.Empresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.auth.ClerkSyncService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * google-cuenta-elevada: Google da identidad, nunca privilegios. Login social simulado (el servicio recibe el correo
 * verificado que daría el token de Clerk) sobre un ADMIN y un dueño con 2FA: sesión de comprador sin refresh, con la
 * que todo endpoint de admin o de negocio da 403. El login con contraseña de esas cuentas queda igual. Datos ficticios.
 */
@DisplayName("google-cuenta-elevada: la sesión de comprador del login social no da privilegios")
class SesionCompradorCuentaElevadaTest extends BaseIntegrationTest {

    @Autowired private ClerkSyncService clerkSyncService;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ObjectMapper mapper;

    @AfterEach
    void limpiarEmpresas() {
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private AuthResponse loginGoogleSimulado(Usuario u, String clerkId) {
        return clerkSyncService.sync(clerkId, u.getCorreo(), "Nombre", "Ficticio", "", true);
    }

    private int st(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mockMvc.perform(req.header("Authorization", bearer)).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("ADMIN por Google: sesión de comprador, sin refresh, con el clerkId vinculado")
    void adminRecibeSesionComprador() {
        AuthResponse r = loginGoogleSimulado(adminUser, "user_sim_admin");

        assertThat(r.getRol()).isEqualTo(Constants.ROL_USUARIO_FINAL);
        assertThat(r.getCuentaElevada()).isEqualTo(ClerkSyncService.ELEVADA_ADMIN);
        assertThat(r.getRefreshToken()).isNull();
        assertThat(r.getEmpresaId()).isNull();
        assertThat(r.getEmpresaSlug()).isNull();
        assertThat(r.getPermisos()).isEmpty();
        assertThat(r.getRolEquipo()).isNull();
        assertThat(jwtUtil.isSesionCompradorToken(r.getAccessToken())).isTrue();
        assertThat(jwtUtil.extractRol(r.getAccessToken())).isEqualTo(Constants.ROL_USUARIO_FINAL);
        assertThat(jwtUtil.extractEmpresaId(r.getAccessToken())).isNull();
        assertThat(refreshTokenRepository.count()).isZero();
        assertThat(usuarioRepository.findById(adminUser.getId()).orElseThrow().getClerkUserId()).isEqualTo("user_sim_admin");
    }

    @Test
    @DisplayName("ADMIN por Google: los endpoints de admin dan 403 (con su token normal, 200)")
    void adminSesionCompradorNoEntraAlPanel() throws Exception {
        String comprador = "Bearer " + loginGoogleSimulado(adminUser, "user_sim_admin").getAccessToken();

        assertThat(st(get("/api/admin/asignar/buscar-cliente?q=zeta"), adminToken)).isEqualTo(200);
        assertThat(st(get("/api/admin/asignar/buscar-cliente?q=zeta"), comprador)).isEqualTo(403);
        // El bypass de ADMIN en CompanyScope tampoco aplica: no ve el perfil de otra persona.
        assertThat(st(get("/api/usuarios/" + testUser.getId()), adminToken)).isEqualTo(200);
        assertThat(st(get("/api/usuarios/" + testUser.getId()), comprador)).isEqualTo(403);
        // Su propio perfil sí (es comprador).
        assertThat(st(get("/api/usuarios/" + adminUser.getId()), comprador)).isEqualTo(200);
    }

    @Test
    @DisplayName("Sesión de comprador: rutas de cuenta que suben de privilegio dan 403 SESION_COMPRADOR")
    void rutasDeCuentaVedadas() throws Exception {
        String comprador = "Bearer " + loginGoogleSimulado(adminUser, "user_sim_admin").getAccessToken();
        for (String ruta : List.of("/api/auth/cambiar-negocio", "/api/auth/nuevo-negocio", "/api/auth/2fa/setup",
                "/api/auth/2fa/disable", "/api/auth/webauthn/register/start", "/api/auth/change-password",
                "/api/auth/upgrade-emprendedor", "/api/cuenta/cierre")) {
            mockMvc.perform(post(ruta).header("Authorization", comprador)
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SESION_COMPRADOR"));
        }
        mockMvc.perform(get("/api/auth/mis-negocios").header("Authorization", comprador))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Refresh: la sesión de comprador no tiene refresh y no sube de privilegio")
    void refreshNoSubeDePrivilegio() throws Exception {
        AuthResponse r = loginGoogleSimulado(adminUser, "user_sim_admin");
        assertThat(r.getRefreshToken()).isNull();
        // Sin refresh token ni cookie: 400, nunca un access token nuevo.
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.accessToken").doesNotExist());
        // El access token de comprador presentado como refresh tampoco sirve.
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("refreshToken", r.getAccessToken()))))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("ADMIN con contraseña: igual que antes, rol ADMIN y refresh token")
    void adminConContrasenaIgual() throws Exception {
        loginGoogleSimulado(adminUser, "user_sim_admin");
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("correo", adminUser.getCorreo(), "contrasena", "Test1234!"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.rol").value(Constants.ROL_ADMIN))
            .andExpect(jsonPath("$.refreshToken").isNotEmpty())
            .andExpect(jsonPath("$.cuentaElevada").doesNotExist());
    }

    @Test
    @DisplayName("Dueño con 2FA por Google: comprador sin negocio; los endpoints de negocio dan 403")
    void duenoConDosPasosSesionComprador() throws Exception {
        Usuario dueno = duenoConNegocio("dueno.sim2fa@test.cr", "sim-2fa", true, true);
        AuthResponse r = loginGoogleSimulado(dueno, "user_sim_dueno");

        assertThat(r.getRol()).isEqualTo(Constants.ROL_USUARIO_FINAL);
        assertThat(r.getCuentaElevada()).isEqualTo(ClerkSyncService.ELEVADA_NEGOCIO);
        assertThat(r.getEmpresaId()).isNull();
        assertThat(r.getRefreshToken()).isNull();

        String completo = "Bearer " + jwtUtil.generateTokenFull(dueno.getCorreo(), dueno.getId(),
            Constants.ROL_EMPRENDEDOR, dueno.getEmpresaId(), "sim-2fa", List.of());
        String comprador = "Bearer " + r.getAccessToken();
        assertThat(st(get("/api/empresa/fiscal"), completo)).isNotEqualTo(403);
        assertThat(st(get("/api/empresa/fiscal"), comprador)).isEqualTo(403);
    }

    @Test
    @DisplayName("Dueño con 2FA con contraseña: sigue pidiendo el segundo paso (sin tokens)")
    void duenoConDosPasosContrasenaIgual() throws Exception {
        Usuario dueno = duenoConNegocio("dueno.sim2fa@test.cr", "sim-2fa", true, true);
        loginGoogleSimulado(dueno, "user_sim_dueno");
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("correo", dueno.getCorreo(), "contrasena", "Test1234!"))))
            .andExpect(jsonPath("$.accessToken").doesNotExist())
            .andExpect(jsonPath("$.cuentaElevada").doesNotExist());
    }

    @Test
    @DisplayName("Dueño verificado y sin 2FA por Google: entra con su rol completo, como hoy")
    void duenoVerificadoSinDosPasosIgual() {
        Usuario dueno = duenoConNegocio("dueno.simok@test.cr", "sim-ok", true, false);
        AuthResponse r = loginGoogleSimulado(dueno, "user_sim_ok");

        assertThat(r.getRol()).isEqualTo(Constants.ROL_EMPRENDEDOR);
        assertThat(r.getCuentaElevada()).isNull();
        assertThat(r.getEmpresaId()).isEqualTo(dueno.getEmpresaId());
        assertThat(r.getRefreshToken()).isNotBlank();
        assertThat(jwtUtil.isSesionCompradorToken(r.getAccessToken())).isFalse();
    }

    private Usuario duenoConNegocio(String correo, String slug, boolean correoVerificado, boolean dosPasos) {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Negocio " + slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e = empresaRepository.saveAndFlush(e);
        Rol rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Usuario u = crearUsuario(correo, "Dueno Ficticio", rol);
        u.setEmpresa(e);
        u.setCorreoVerificado(correoVerificado);
        u.setTwoFactorEnabled(dosPasos);
        return usuarioRepository.saveAndFlush(u);
    }
}
