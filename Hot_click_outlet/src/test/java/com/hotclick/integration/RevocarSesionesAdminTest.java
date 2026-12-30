package com.hotclick.integration;

import com.hotclick.model.RefreshToken;
import com.hotclick.model.Usuario;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.service.auth.AdminDosPasosPolicy;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** R2: revocar las sesiones de administración es una acción explícita, solo de ADMIN y solo con la política encendida. */
@DisplayName("POST /api/admin/sesiones-admin/revocar")
class RevocarSesionesAdminTest extends BaseIntegrationTest {

    private static final String URL = "/api/admin/sesiones-admin/revocar";

    @Autowired private AdminDosPasosPolicy politica;
    @Autowired private SesionesUsuarioService sesionesUsuarioService;

    @AfterEach
    void apagarPolitica() {
        politica(false);
    }

    private void politica(boolean encendida) {
        ReflectionTestUtils.setField(politica, "activo", encendida);
    }

    private void sesion(Usuario u) {
        RefreshToken rt = new RefreshToken();
        rt.setUsuario(u);
        rt.setToken(RefreshTokenService.hashToken(UUID.randomUUID().toString()));
        rt.setExpiresAt(LocalDateTime.now().plusDays(10));
        refreshTokenRepository.saveAndFlush(rt);
    }

    private List<RefreshToken> de(Usuario u) {
        return refreshTokenRepository.findAll().stream()
            .filter(r -> r.getUsuario().getId().equals(u.getId())).toList();
    }

    @Test
    @DisplayName("encendida: revoca las de todos los ADMIN, conserva sus roles y no toca las de un comprador")
    void encendidaRevocaSoloAdmins() throws Exception {
        Usuario otroAdmin = crearUsuario("admin-dos@test.cr", "PRUEBA QA Admin", obtenerOCrearRol(Constants.ROL_ADMIN, 10));
        sesion(adminUser); sesion(adminUser); sesion(otroAdmin); sesion(testUser);
        politica(true);

        mockMvc.perform(post(URL).header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.cuentas").value(2));

        for (Usuario admin : List.of(adminUser, otroAdmin)) {
            assertThat(de(admin)).isNotEmpty().allSatisfy(r -> assertThat(r.getRevokedAt()).isNotNull());
            Usuario recargado = usuarioRepository.findByIdWithRoles(admin.getId()).orElseThrow();
            assertThat(recargado.getSesionesInvalidadasEn()).isNotNull();
            assertThat(recargado.getRoles()).extracting("nombreRol").containsExactly(Constants.ROL_ADMIN);
        }
        assertThat(de(testUser)).hasSize(1).allSatisfy(r -> assertThat(r.getRevokedAt()).isNull());
    }

    @Test
    @DisplayName("apagada: 409 y las sesiones siguen vivas")
    void apagadaNoTocaNada() throws Exception {
        sesion(adminUser);
        mockMvc.perform(post(URL).header("Authorization", adminToken)).andExpect(status().isConflict());
        assertThat(de(adminUser)).hasSize(1).allSatisfy(r -> assertThat(r.getRevokedAt()).isNull());
    }

    @Test
    @DisplayName("un comprador o alguien sin sesión no puede pedirlo")
    void soloAdmin() throws Exception {
        politica(true);
        sesion(adminUser);
        mockMvc.perform(post(URL).header("Authorization", userToken)).andExpect(status().isForbidden());
        mockMvc.perform(post(URL)).andExpect(r -> assertThat(r.getResponse().getStatus()).isIn(401, 403));
        assertThat(de(adminUser)).allSatisfy(r -> assertThat(r.getRevokedAt()).isNull());
    }

    @Test
    @DisplayName("B3: el corte masivo solo marca sesionesInvalidadasEn y no pisa un cambio hecho después de leer la cuenta")
    void corteSoloMarcaNoPisaCambios() {
        Usuario leida = usuarioRepository.findByIdWithRoles(testUser.getId()).orElseThrow();
        // Cambio simultáneo de otra petición, después de que el cierre masivo ya leyó la cuenta.
        Usuario otra = usuarioRepository.findByIdWithRoles(testUser.getId()).orElseThrow();
        otra.setNombre("Nombre cambiado en el medio");
        usuarioRepository.saveAndFlush(otra);

        sesionesUsuarioService.cortarSesionesSoloMarca(leida);

        Usuario final_ = usuarioRepository.findByIdWithRoles(testUser.getId()).orElseThrow();
        assertThat(final_.getNombre()).isEqualTo("Nombre cambiado en el medio");
        assertThat(final_.getSesionesInvalidadasEn()).isNotNull();
    }
}
