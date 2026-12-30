package com.hotclick.integration;

import com.hotclick.model.CodigoOtp;
import com.hotclick.model.TipoOtp;
import com.hotclick.repository.CodigoOtpRepository;
import com.hotclick.repository.TipoOtpRepository;
import com.hotclick.service.PasswordResetService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

/** Verificar el código de recuperación: el contador de intentos solo se reinicia en la petición que lo consume. */
@DisplayName("[Auth] Código de recuperación: consumo e intentos")
class PasswordResetConsumoTest extends BaseIntegrationTest {

    private static final String CODIGO = "123456";
    private static final int INTENTOS_PREVIOS = 3;

    @MockitoSpyBean private CodigoOtpRepository codigos;
    @Autowired private TipoOtpRepository tipos;
    @Autowired private PasswordResetService passwordResetService;

    private Long otpId;

    @BeforeEach
    void plantarCodigo() {
        TipoOtp tipo = tipos.findByNombre(Constants.OTP_TIPO_RESET_PASSWORD).orElseGet(() -> {
            TipoOtp t = new TipoOtp();
            t.setNombre(Constants.OTP_TIPO_RESET_PASSWORD);
            t.setTiempoExpiracionSeg(600);
            t.setLongitudCodigo(6);
            t.setEstado(1);
            return tipos.saveAndFlush(t);
        });
        CodigoOtp otp = new CodigoOtp();
        otp.setUsuario(testUser);
        otp.setTipoOtp(tipo);
        otp.setCodigoHash(passwordEncoder.encode(CODIGO));
        otp.setExpiresAt(LocalDateTime.now(Constants.ZONA_CR).plusMinutes(10));
        otp.setAttempts(INTENTOS_PREVIOS);
        otp.setActiveFlag(true);
        otpId = codigos.saveAndFlush(otp).getIdOtpCode();
    }

    @AfterEach
    void limpiarCodigos() {
        codigos.deleteAll();
    }

    private CodigoOtp guardado() {
        return codigos.findById(otpId).orElseThrow();
    }

    @Test
    @DisplayName("al verificar, el código queda consumido y el paso 3 arranca sin intentos gastados")
    void verificado_quedaConsumidoYSinIntentos() {
        passwordResetService.verificarCodigo(testUser.getCorreo(), CODIGO);

        assertThat(guardado().getActiveFlag()).isFalse();
        assertThat(guardado().getUsedAt()).isNotNull();
        assertThat(guardado().getAttempts()).isZero();
    }

    @Test
    @DisplayName("si otra petición ganó el consumo, la perdedora no reescribe la fila")
    void perdedora_noDeshaceElConsumo() {
        doAnswer(inv -> {
            // La otra petición lo consume justo antes; misma conexión que la transacción en curso.
            jdbcTemplate.update("UPDATE hot_click_codigo_otp_tb SET active_flag = FALSE, used_at = CURRENT_TIMESTAMP "
                + "WHERE id_otp_code = ?", otpId);
            return 0;
        }).when(codigos).consumir(anyLong(), any());

        assertThatThrownBy(() -> passwordResetService.verificarCodigo(testUser.getCorreo(), CODIGO))
            .isInstanceOf(IllegalStateException.class);

        assertThat(guardado().getActiveFlag()).as("sigue consumido").isFalse();
        assertThat(guardado().getUsedAt()).isNotNull();
        assertThat(guardado().getAttempts()).isEqualTo(INTENTOS_PREVIOS + 1);
    }
}
