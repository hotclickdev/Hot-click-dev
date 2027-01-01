package com.hotclick.integration;

import com.hotclick.model.RefreshToken;
import com.hotclick.model.Usuario;
import com.hotclick.service.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Sesiones abiertas: ver y cerrar cada una")
class MisSesionesTest extends BaseIntegrationTest {

    private static final String URL = "/api/auth/refresh/sesiones";

    private RefreshToken sesion(Usuario u, String raw, String dispositivo) {
        RefreshToken rt = new RefreshToken();
        rt.setUsuario(u);
        rt.setToken(RefreshTokenService.hashToken(raw));
        rt.setDispositivo(dispositivo);
        rt.setExpiresAt(LocalDateTime.now().plusDays(10));
        return refreshTokenRepository.saveAndFlush(rt);
    }

    private RefreshToken recargar(RefreshToken rt) {
        return refreshTokenRepository.findById(rt.getId()).orElseThrow();
    }

    @Test
    @DisplayName("lista solo las propias, marca la de este equipo y no expone el token")
    void listaPropias() throws Exception {
        sesion(testUser, "raw-a", "Chrome · Android");
        sesion(testUser, "raw-b", null);
        sesion(adminUser, "raw-admin", "Edge · Windows");

        mockMvc.perform(get(URL).header("Authorization", userToken)
                .cookie(new Cookie(RefreshTokenService.COOKIE_NAME, "raw-a")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].actual").value(false))
            .andExpect(jsonPath("$.data[1].actual").value(true))
            .andExpect(jsonPath("$.data[1].dispositivo").value("Chrome · Android"))
            .andExpect(jsonPath("$.data[0].token").doesNotExist());
    }

    @Test
    @DisplayName("cerrar una no toca las demás, y presentarla después no cuenta como robo")
    void cierraUna() throws Exception {
        RefreshToken a = sesion(testUser, "raw-a", null);
        RefreshToken b = sesion(testUser, "raw-b", null);

        mockMvc.perform(post(URL + "/" + a.getId() + "/cerrar").header("Authorization", userToken))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"raw-a\"}"))
            .andExpect(status().isUnauthorized());

        assertThat(recargar(a).getMotivoRevocacion()).isEqualTo(RefreshTokenService.MOTIVO_CERRADA);
        assertThat(recargar(b).getRevokedAt()).isNull();
    }

    @Test
    @DisplayName("no se puede cerrar la sesión de otra persona")
    void ajenaDa404() throws Exception {
        RefreshToken ajena = sesion(adminUser, "raw-admin", null);

        mockMvc.perform(post(URL + "/" + ajena.getId() + "/cerrar").header("Authorization", userToken))
            .andExpect(status().isNotFound());

        assertThat(recargar(ajena).getRevokedAt()).isNull();
    }

    @Test
    @DisplayName("sin sesión no se puede listar")
    void sinSesionRechaza() throws Exception {
        mockMvc.perform(get(URL)).andExpect(result ->
            assertThat(result.getResponse().getStatus()).isIn(401, 403));
    }
}
