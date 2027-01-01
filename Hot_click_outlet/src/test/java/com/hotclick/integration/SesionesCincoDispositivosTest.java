package com.hotclick.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.RefreshTokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * H-41 (decisión del dueño 2026-12-11): hasta 5 dispositivos con sesión a la vez. Al entrar en el 6.º se cierra
 * solo el más viejo (y su refresh devuelve el código «otro dispositivo»); cerrar sesión cierra solo esa sesión.
 */
@DisplayName("H-41 — hasta 5 dispositivos con sesión a la vez")
class SesionesCincoDispositivosTest extends BaseIntegrationTest {

    private static final String CORREO = "testuser@hotclick.cr";
    private static final String CLAVE = "Test1234!";

    @Autowired private ObjectMapper mapper;

    @Test
    @DisplayName("6.º login cierra solo la sesión más vieja; las otras 5 siguen renovando")
    void sextoLogin_cierraSoloLaMasVieja() throws Exception {
        List<String> refresh = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            refresh.add(mapper.readTree(doLogin(CORREO, CLAVE)).path("refreshToken").asText());
        }

        refrescar(refresh.get(0))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.data.codigo").value(RefreshTokenService.CODIGO_OTRO_DISPOSITIVO))
            .andExpect(jsonPath("$.message").value("Tu sesión se cerró porque entraste desde otro dispositivo."));

        // La sesión desplazada no dispara la alarma de reuso: las otras 5 siguen vivas.
        for (int i = 1; i < 6; i++) {
            refrescar(refresh.get(i)).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
        }
    }

    @Test
    @DisplayName("cerrar sesión en un dispositivo no cierra la del otro")
    void logoutIndividual() throws Exception {
        String a = mapper.readTree(doLogin(CORREO, CLAVE)).path("refreshToken").asText();
        String b = mapper.readTree(doLogin(CORREO, CLAVE)).path("refreshToken").asText();

        mockMvc.perform(post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("refreshToken", a))))
            .andExpect(status().isOk());

        refrescar(a).andExpect(status().isUnauthorized());
        refrescar(b).andExpect(status().isOk());
    }

    @Test
    @DisplayName("la ruta que usa la app queda bajo el Path de la cookie y cierra solo ese equipo")
    void logoutPorCookie() throws Exception {
        String a = mapper.readTree(doLogin(CORREO, CLAVE)).path("refreshToken").asText();
        String b = mapper.readTree(doLogin(CORREO, CLAVE)).path("refreshToken").asText();
        String ruta = "/api/auth/refresh/logout";
        org.assertj.core.api.Assertions.assertThat(ruta).startsWith(RefreshTokenService.COOKIE_PATH + "/");

        mockMvc.perform(post(ruta)
                .cookie(new jakarta.servlet.http.Cookie(RefreshTokenService.COOKIE_NAME, a)))
            .andExpect(status().isOk());

        refrescar(a).andExpect(status().isUnauthorized());
        refrescar(b).andExpect(status().isOk());
    }

    private String doLogin(String correo, String pass) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("correo", correo, "contrasena", pass))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private ResultActions refrescar(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsString(Map.of("refreshToken", token))));
    }
}
