package com.hotclick.security;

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

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Guardar entera una copia de la cuenta leída antes no deshace lo que otra petición gastó en el medio. */
@DisplayName("[2FA] un guardado con una copia vieja no revive códigos ya usados")
class GuardadoConCopiaViejaTest extends BaseIntegrationTest {

    @Autowired private TwoFactorService twoFactorService;

    private String codigo;

    @BeforeEach
    void activarApp() throws Exception {
        String semilla = new DefaultSecretGenerator().generate();
        testUser.addMethod(Constants.METODO_2FA_TOTP);
        testUser.setTwoFactorSecret(twoFactorService.encryptForStorage(semilla));
        testUser.setRecoveryCodes("[\"a\",\"b\"]");
        testUser = usuarioRepository.saveAndFlush(testUser);
        codigo = new DefaultCodeGenerator().generate(semilla, Math.floorDiv(System.currentTimeMillis() / 1000, 30));
    }

    private Usuario cargar() {
        return usuarioRepository.findById(testUser.getId()).orElseThrow();
    }

    private static List<String> tanda() {
        return IntStream.range(0, 8).mapToObj(i -> "nuevo" + i).toList();
    }

    @Test
    @DisplayName("el código de la app gastado sigue gastado después de guardar la copia vieja")
    void codigoDeLaApp_sigueGastado() {
        Usuario vieja = cargar();
        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isTrue();

        vieja.setNombre("Otro nombre");
        usuarioRepository.saveAndFlush(vieja);

        assertThat(cargar().getNombre()).isEqualTo("Otro nombre");
        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isFalse();
    }

    @Test
    @DisplayName("el código de recuperación gastado no vuelve a la lista")
    void codigoDeRecuperacion_noVuelve() {
        Usuario vieja = cargar();
        assertThat(twoFactorService.consumeRecoveryCode(cargar(), List.of("b"))).isTrue();

        usuarioRepository.saveAndFlush(vieja);

        assertThat(twoFactorService.jsonToCodes(cargar().getRecoveryCodes())).containsExactly("b");
    }

    @Test
    @DisplayName("tampoco el último que quedaba")
    void ultimoCodigoDeRecuperacion_noVuelve() {
        assertThat(twoFactorService.consumeRecoveryCode(cargar(), List.of("b"))).isTrue();
        Usuario vieja = cargar();
        assertThat(twoFactorService.consumeRecoveryCode(cargar(), new ArrayList<>())).isTrue();

        usuarioRepository.saveAndFlush(vieja);

        assertThat(twoFactorService.jsonToCodes(cargar().getRecoveryCodes())).isEmpty();
    }

    @Test
    @DisplayName("una tanda nueva reemplaza a la anterior, también cuando ya no quedaba ninguno")
    void tandaNueva_seGuarda() {
        Usuario u = cargar();
        u.setRecoveryCodes(twoFactorService.codesToJson(tanda()));
        usuarioRepository.saveAndFlush(u);
        assertThat(twoFactorService.jsonToCodes(cargar().getRecoveryCodes())).isEqualTo(tanda());

        assertThat(twoFactorService.consumeRecoveryCode(cargar(), new ArrayList<>())).isTrue();
        Usuario otra = cargar();
        otra.setRecoveryCodes(twoFactorService.codesToJson(tanda()));
        usuarioRepository.saveAndFlush(otra);

        assertThat(twoFactorService.jsonToCodes(cargar().getRecoveryCodes())).hasSize(8);
    }

    @Test
    @DisplayName("quitar la app sigue borrando el registro de uso y los códigos")
    void quitarLaApp_borra() {
        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isTrue();

        Usuario u = cargar();
        u.removeMethod(Constants.METODO_2FA_TOTP);
        u.setTwoFactorSecret(null);
        u.setTotpLastUsedOtp(null);
        u.setTotpLastUsedAt(null);
        u.setRecoveryCodes(null);
        usuarioRepository.saveAndFlush(u);

        Usuario tras = cargar();
        assertThat(tras.getTotpLastUsedOtp()).isNull();
        assertThat(tras.getTotpLastUsedAt()).isNull();
        assertThat(tras.getRecoveryCodes()).isNull();
    }
}
