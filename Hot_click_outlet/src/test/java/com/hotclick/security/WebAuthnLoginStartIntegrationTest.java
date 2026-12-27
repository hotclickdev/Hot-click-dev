package com.hotclick.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.integration.BaseIntegrationTest;
import com.hotclick.model.WebAuthnCredential;
import com.hotclick.repository.WebAuthnCredentialRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** /api/auth/webauthn/login/start es público: mismas respuestas exista o no la cuenta, y con tope por correo y por IP. */
@DisplayName("[Passkeys] login/start público: sin enumeración y con límite")
class WebAuthnLoginStartIntegrationTest extends BaseIntegrationTest {

    private static final String RUTA = "/api/auth/webauthn/login/start";

    @Autowired private WebAuthnCredentialRepository credenciales;
    @Autowired private ObjectMapper mapper;

    @AfterEach
    void limpiar() {
        credenciales.deleteAll();
    }

    private MockHttpServletResponse start(Object email) throws Exception {
        Map<String, Object> cuerpo = new java.util.HashMap<>();
        cuerpo.put("email", email);
        return mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(cuerpo)))
            .andReturn().getResponse();
    }

    private void darleUnaLlave(com.hotclick.model.Usuario u) {
        WebAuthnCredential c = new WebAuthnCredential();
        c.setUsuario(u);
        c.setCredentialId("AQIDBAUGBwgJCgsMDQ4PEA");
        c.setPublicKeyCose("AAAA");
        c.setSignCount(0);
        credenciales.saveAndFlush(c);
    }

    private static Set<String> campos(JsonNode nodo) {
        Set<String> campos = new HashSet<>();
        nodo.fieldNames().forEachRemaining(campos::add);
        return campos;
    }

    @Test
    @DisplayName("cuenta con llave, cuenta sin llave y correo inexistente: todas 200 con {options} de la misma forma")
    void sinEnumeracion() throws Exception {
        darleUnaLlave(testUser);

        MockHttpServletResponse conLlave = start(testUser.getCorreo());
        MockHttpServletResponse sinLlave = start(adminUser.getCorreo());
        MockHttpServletResponse inexistente = start("nadie-existe@hotclick.cr");

        for (MockHttpServletResponse r : new MockHttpServletResponse[]{conLlave, sinLlave, inexistente}) {
            assertThat(r.getStatus()).isEqualTo(200);
        }
        JsonNode real = mapper.readTree(mapper.readTree(conLlave.getContentAsString()).get("options").asText()).get("publicKey");
        for (MockHttpServletResponse r : new MockHttpServletResponse[]{sinLlave, inexistente}) {
            JsonNode cuerpo = mapper.readTree(r.getContentAsString());
            assertThat(campos(cuerpo)).containsExactly("options");
            JsonNode opciones = mapper.readTree(cuerpo.get("options").asText()).get("publicKey");
            assertThat(campos(opciones)).isEqualTo(campos(real));
            assertThat(opciones.get("allowCredentials")).hasSize(1);
        }
    }

    @Test
    @DisplayName("correo vacío, ausente o sin arroba: el mismo 400")
    void invalidos() throws Exception {
        String esperado = "{\"error\":\"No se pudo iniciar el acceso con la llave de seguridad.\"}";
        for (Object malo : new Object[]{null, "", "sin-arroba"}) {
            MockHttpServletResponse r = start(malo);
            assertThat(r.getStatus()).isEqualTo(400);
            assertThat(r.getContentAsString()).isEqualTo(esperado);
        }
    }

    @Test
    @DisplayName("por correo, cuenta inexistente: el sexto intento en la ventana recibe 429 (con otra caja también); otro correo sigue pasando")
    void topePorCorreoInexistente() throws Exception {
        for (int i = 0; i < 5; i++) assertThat(start("nadie-existe@hotclick.cr").getStatus()).isEqualTo(200);
        assertThat(start("Nadie-Existe@hotclick.cr").getStatus()).isEqualTo(429);

        assertThat(start("otro@hotclick.cr").getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("por correo, cuenta con llave: el mismo tope y el mismo 429 que una cuenta inexistente")
    void topePorCorreoExistente() throws Exception {
        darleUnaLlave(testUser);
        for (int i = 0; i < 5; i++) assertThat(start(testUser.getCorreo()).getStatus()).isEqualTo(200);

        MockHttpServletResponse r = start(testUser.getCorreo());

        assertThat(r.getStatus()).isEqualTo(429);
        assertThat(r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).isEqualTo(
            "{\"error\":\"Demasiados intentos. Esperá un momento antes de volver a intentar.\"}");
    }

    @Test
    @DisplayName("por IP: el undécimo intento en un minuto recibe 429 aunque cada uno use un correo distinto")
    void topePorIp() throws Exception {
        for (int i = 0; i < 10; i++) assertThat(start("azar" + i + "@hotclick.cr").getStatus()).isEqualTo(200);

        assertThat(start("azar10@hotclick.cr").getStatus()).isEqualTo(429);
    }
}
