package com.hotclick.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.integration.BaseIntegrationTest;
import com.hotclick.model.Usuario;
import com.hotclick.service.TwoFactorService;
import com.hotclick.utils.Constants;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Regenerar códigos de recuperación, desactivar la app y rotar su secreto con la app ya activa exigen un código de la
 * app que no se haya usado ya: uno capturado no sirve una segunda vez en esas pantallas.
 */
@DisplayName("[2FA] un código de la app no se reusa para regenerar, desactivar ni rotar el secreto")
class TwoFactorCodigoSinReusoTest extends BaseIntegrationTest {

    private static final String PASS = "Test1234!";

    @Autowired private ObjectMapper mapper;
    @Autowired private TwoFactorService twoFactorService;

    private String semilla;
    private String codigo;

    @BeforeEach
    void activarApp() throws Exception {
        semilla = new DefaultSecretGenerator().generate();
        testUser.setTwoFactorEnabled(true);
        testUser.addMethod(Constants.METODO_2FA_TOTP);
        testUser.setTwoFactorSecret(twoFactorService.encryptForStorage(semilla));
        testUser.setRecoveryCodes("[\"viejo\"]");
        testUser = usuarioRepository.saveAndFlush(testUser);
        codigo = new DefaultCodeGenerator().generate(semilla, Math.floorDiv(System.currentTimeMillis() / 1000, 30));
    }

    private Usuario recargar() {
        return usuarioRepository.findById(testUser.getId()).orElseThrow();
    }

    private int llamar(String ruta, Map<String, String> body) throws Exception {
        return mockMvc.perform(post("/api/auth/2fa/" + ruta)
                .header("Authorization", userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body)))
            .andReturn().getResponse().getStatus();
    }

    // ── regenerar códigos de recuperación ────────────────────────────────────

    @Test
    @DisplayName("regenerar: el primer uso del código pasa y repetirlo da 401 sin tocar los códigos nuevos")
    void regenerar_elMismoCodigoNoSirveDosVeces() throws Exception {
        assertThat(llamar("recovery-codes/regenerate", Map.of("code", codigo))).isEqualTo(200);
        String generados = recargar().getRecoveryCodes();
        assertThat(generados).isNotEqualTo("[\"viejo\"]");

        assertThat(llamar("recovery-codes/regenerate", Map.of("code", codigo))).isEqualTo(401);
        assertThat(recargar().getRecoveryCodes()).isEqualTo(generados);
    }

    @Test
    @DisplayName("regenerar: un código ya gastado en otro lado (p. ej. en el login) da 401")
    void regenerar_codigoYaGastado_401() throws Exception {
        assertThat(twoFactorService.verifyCodeWithReplayProtection(recargar(), codigo)).isTrue();

        assertThat(llamar("recovery-codes/regenerate", Map.of("code", codigo))).isEqualTo(401);
        assertThat(recargar().getRecoveryCodes()).isEqualTo("[\"viejo\"]");
    }

    @Test
    @DisplayName("regenerar: dos peticiones simultáneas con el mismo código, una pasa (200) y la otra recibe 401")
    void regenerar_enParalelo_unaSolaPasa() throws Exception {
        Callable<Integer> regenerar = () -> llamar("recovery-codes/regenerate", Map.of("code", codigo));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch listos = new CountDownLatch(2);
            List<Future<Integer>> futuros = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futuros.add(pool.submit(() -> {
                    listos.countDown();
                    assertThat(listos.await(10, TimeUnit.SECONDS)).isTrue();
                    return regenerar.call();
                }));
            }
            List<Integer> estados = new ArrayList<>();
            for (Future<Integer> f : futuros) estados.add(f.get(60, TimeUnit.SECONDS));
            assertThat(estados).containsExactlyInAnyOrder(200, 401);
        } finally {
            pool.shutdownNow();
        }
    }

    // ── desactivar la app ────────────────────────────────────────────────────

    @Test
    @DisplayName("desactivar: un código ya gastado da 401 y la app sigue activa")
    void desactivar_codigoYaGastado_401() throws Exception {
        assertThat(twoFactorService.verifyCodeWithReplayProtection(recargar(), codigo)).isTrue();

        assertThat(llamar("disable", Map.of("contrasena", PASS, "code", codigo))).isEqualTo(401);
        assertThat(recargar().hasTotpEnabled()).isTrue();
    }

    @Test
    @DisplayName("desactivar: con la contraseña mala el código no se gasta y se puede reintentar con la buena")
    void desactivar_contrasenaMala_noQuemaElCodigo() throws Exception {
        assertThat(llamar("disable", Map.of("contrasena", "Otra1234!", "code", codigo))).isEqualTo(401);
        assertThat(recargar().getTotpLastUsedOtp()).isNull();

        assertThat(llamar("disable", Map.of("contrasena", PASS, "code", codigo))).isEqualTo(200);
        assertThat(recargar().hasTotpEnabled()).isFalse();
    }

    @Test
    @DisplayName("desactivar: el código con el que se activó la app no sirve para quitarla (activar lo deja gastado)")
    void desactivar_codigoConElQueSeActivo_401() throws Exception {
        testUser.setTwoFactorPendingSecret(twoFactorService.encryptForStorage(semilla));
        testUser = usuarioRepository.saveAndFlush(testUser);

        assertThat(llamar("activate", Map.of("code", codigo, "contrasena", PASS))).isEqualTo(200);
        assertThat(recargar().getTotpLastUsedOtp()).isEqualTo(codigo);

        assertThat(llamar("disable", Map.of("contrasena", PASS, "code", codigo))).isEqualTo(401);
        assertThat(recargar().hasTotpEnabled()).isTrue();
        assertThat(recargar().getTotpLastUsedOtp()).isEqualTo(codigo);
    }

    // ── rotar el secreto con la app activa ───────────────────────────────────

    @Test
    @DisplayName("rotar secreto: el primer uso pasa y repetir el código da 401")
    void setup_elMismoCodigoNoSirveDosVeces() throws Exception {
        Map<String, String> cuerpo = Map.of("contrasena", PASS, "code", codigo);
        assertThat(llamar("setup", cuerpo)).isEqualTo(200);
        String pendiente = recargar().getTwoFactorPendingSecret();
        assertThat(pendiente).isNotNull();

        assertThat(llamar("setup", cuerpo)).isEqualTo(401);
        assertThat(recargar().getTwoFactorPendingSecret()).isEqualTo(pendiente);
    }

    @Test
    @DisplayName("rotar secreto: un código ya gastado da 401 sin dejar secreto pendiente")
    void setup_codigoYaGastado_401() throws Exception {
        assertThat(twoFactorService.verifyCodeWithReplayProtection(recargar(), codigo)).isTrue();

        assertThat(llamar("setup", Map.of("contrasena", PASS, "code", codigo))).isEqualTo(401);
        assertThat(recargar().getTwoFactorPendingSecret()).isNull();
    }
}
