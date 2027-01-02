package com.hotclick.integration;

import com.hotclick.model.Usuario;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La reversión contra la base real: un fallo a medias no deja a un ADMIN con la app activa y sin códigos. */
@DisplayName("[2FA] /elevar/totp/activar es todo o nada")
class ElevarTotpActivarRollbackTest extends BaseIntegrationTest {

    @Autowired private TwoFactorService twoFactorService;
    @MockitoSpyBean private UsuarioService usuarioService;

    @Test
    @DisplayName("falla el guardado después del reclamo: no queda nada activado y se puede reintentar")
    void falloAMediasNoActivaNada() throws Exception {
        String semilla = new DefaultSecretGenerator().generate();
        String pendiente = twoFactorService.encryptForStorage(semilla);
        adminUser.setTwoFactorPendingSecret(pendiente);
        adminUser = usuarioRepository.saveAndFlush(adminUser);
        String token = "Bearer " + jwtUtil.generateTokenComprador(adminUser.getCorreo(), adminUser.getId());
        String cuerpo = "{\"code\":\""
            + new DefaultCodeGenerator().generate(semilla, Math.floorDiv(System.currentTimeMillis() / 1000, 30))
            + "\"}";

        doThrow(new IllegalStateException("base caída")).when(usuarioService).guardar(any(Usuario.class));
        mockMvc.perform(post("/api/auth/elevar/totp/activar").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isInternalServerError());

        Usuario tras = usuarioRepository.findById(adminUser.getId()).orElseThrow();
        assertThat(tras.getTwoFactorPendingSecret()).isEqualTo(pendiente);
        assertThat(tras.getTwoFactorSecret()).isNull();
        assertThat(tras.getTwoFactorEnabled()).isNotEqualTo(Boolean.TRUE);
        assertThat(tras.hasTotpEnabled()).isFalse();
        assertThat(tras.getRecoveryCodes()).isNull();
        assertThat(tras.getTotpLastUsedOtp()).isNull();

        reset(usuarioService);
        mockMvc.perform(post("/api/auth/elevar/totp/activar").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.recoveryCodes").isNotEmpty());
    }
}
