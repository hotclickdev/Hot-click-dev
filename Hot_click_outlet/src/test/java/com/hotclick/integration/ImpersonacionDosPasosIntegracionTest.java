package com.hotclick.integration;

import com.hotclick.model.RefreshToken;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.auth.AdminDosPasosPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * N1 (revisión 2FA ADMIN 2): el corte de la vista de soporte lanza 403 después de revocar el refresh. La revocación
 * debe confirmarse (base H2 real, transacción real), no deshacerse por rollback.
 */
@DisplayName("[IMPERSONACION] Corte por 2FA obligatorio confirma la revocación")
class ImpersonacionDosPasosIntegracionTest extends BaseIntegrationTest {

    @Autowired private AdminDosPasosPolicy policy;
    @Autowired private RefreshTokenService refreshTokenService;

    @AfterEach
    void apagar() {
        ReflectionTestUtils.setField(policy, "activo", false);
    }

    @Test
    @DisplayName("ADMIN sin 2FA: 403 y el refresh queda revocado en la base")
    void adminSinSegundoFactor_403YRevocaRefresh() throws Exception {
        refreshTokenService.crear(adminUser);
        assertThat(refreshTokenRepository.findActivasByUsuario(adminUser, java.time.LocalDateTime.now()))
            .as("precondición: hay un refresh activo").isNotEmpty();

        ReflectionTestUtils.setField(policy, "activo", true);
        ReflectionTestUtils.setField(policy, "graciaHasta", "");
        ReflectionTestUtils.setField(policy, "excepciones", "");

        mockMvc.perform(post("/api/admin/empresas/1/impersonar").header("Authorization", adminToken))
            .andExpect(status().isForbidden());

        List<RefreshToken> todos = refreshTokenRepository.findAll();
        assertThat(todos).isNotEmpty().allSatisfy(rt -> assertThat(rt.getRevokedAt())
            .as("la revocación debe confirmarse pese al 403").isNotNull());
    }
}
