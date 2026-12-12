package com.hotclick.integration;

import com.hotclick.model.RefreshToken;
import com.hotclick.model.Usuario;
import com.hotclick.service.RefreshTokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seguimiento de #780: «Cerrar sesión en todos los dispositivos». */
@DisplayName("POST /api/auth/cerrar-todas-sesiones")
class CerrarTodasSesionesTest extends BaseIntegrationTest {

    private static final String URL = "/api/auth/cerrar-todas-sesiones";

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
    @DisplayName("revoca todas las sesiones del usuario con motivo TODAS, deja intactas las de otro y devuelve 204")
    void revocaTodasSoloDelUsuario() throws Exception {
        sesion(testUser); sesion(testUser); sesion(testUser);
        sesion(adminUser); sesion(adminUser);

        mockMvc.perform(post(URL).header("Authorization", userToken))
            .andExpect(status().isNoContent())
            .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("hotclick_refresh=;")));

        assertThat(de(testUser)).hasSize(3).allSatisfy(r -> {
            assertThat(r.getRevokedAt()).isNotNull();
            assertThat(r.getMotivoRevocacion()).isEqualTo(RefreshTokenService.MOTIVO_TODAS);
        });
        assertThat(de(adminUser)).hasSize(2).allSatisfy(r -> {
            assertThat(r.getRevokedAt()).isNull();
            assertThat(r.getMotivoRevocacion()).isNull();
        });
        Usuario recargado = usuarioRepository.findById(testUser.getId()).orElseThrow();
        assertThat(recargado.getSesionesInvalidadasEn()).as("los access tokens ya emitidos dejan de valer").isNotNull();
    }

    @Test
    @DisplayName("queda un evento informativo en el log de auditoría de seguridad")
    void auditaElCierre() throws Exception {
        sesion(testUser);
        jdbcTemplate.update("DELETE FROM hot_click_security_audit_log_tb");

        mockMvc.perform(post(URL).header("Authorization", userToken)).andExpect(status().isNoContent());

        Integer n = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM hot_click_security_audit_log_tb WHERE event_type = 'LOGOUT' AND severity = 'LOW' "
                + "AND user_id = ? AND metadata LIKE '%TODAS%'", Integer.class, testUser.getId());
        assertThat(n).isEqualTo(1);
    }

    @Test
    @DisplayName("sin sesión no se puede llamar y no toca ninguna sesión")
    void sinSesionRechaza() throws Exception {
        sesion(testUser);

        mockMvc.perform(post(URL)).andExpect(result ->
            assertThat(result.getResponse().getStatus()).isIn(401, 403));

        assertThat(de(testUser)).allSatisfy(r -> assertThat(r.getRevokedAt()).isNull());
    }
}
