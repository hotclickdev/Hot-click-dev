package com.hotclick.integration;

import com.hotclick.model.CodigoOtp;
import com.hotclick.model.TipoOtp;
import com.hotclick.repository.TipoOtpRepository;
import com.hotclick.repository.CodigoOtpRepository;
import com.hotclick.service.OtpService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** B2: el contador de intentos fallidos del código por correo se guarda aunque la verificación lance error. */
@DisplayName("OtpService.verificarOtp: los intentos fallidos no se revierten")
class OtpIntentosFallidosPersistenTest extends BaseIntegrationTest {

    @Autowired private OtpService otpService;
    @Autowired private CodigoOtpRepository codigoOtpRepository;
    @Autowired private TipoOtpRepository tipoOtpRepository;

    @AfterEach
    void limpiarCodigos() {
        codigoOtpRepository.deleteAll();
    }

    private CodigoOtp activo() {
        return codigoOtpRepository
            .findTopByUsuarioAndTipoOtpNombreAndActiveFlagTrueOrderByIdOtpCodeDesc(testUser, Constants.OTP_TIPO_2FA_LOGIN)
            .orElseThrow();
    }

    @Test
    @DisplayName("cada código incorrecto suma un intento guardado y al llegar al tope el código queda invalidado")
    void intentosFallidosPersisten() {
        tipoOtpRepository.findByNombre(Constants.OTP_TIPO_2FA_LOGIN).orElseGet(() -> {
            TipoOtp t = new TipoOtp();
            t.setNombre(Constants.OTP_TIPO_2FA_LOGIN);
            t.setTiempoExpiracionSeg(300); t.setLongitudCodigo(6); t.setEstado(1);
            return tipoOtpRepository.saveAndFlush(t);
        });
        otpService.enviarOtp(testUser, Constants.OTP_TIPO_2FA_LOGIN);
        long id = activo().getIdOtpCode();

        assertThatThrownBy(() -> otpService.verificarOtp(testUser, Constants.OTP_TIPO_2FA_LOGIN, "000000"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(codigoOtpRepository.findById(id).orElseThrow().getAttempts()).isEqualTo(1);

        assertThatThrownBy(() -> otpService.verificarOtp(testUser, Constants.OTP_TIPO_2FA_LOGIN, "000000"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(codigoOtpRepository.findById(id).orElseThrow().getAttempts()).isEqualTo(2);

        for (int i = 2; i < Constants.OTP_MAX_INTENTOS; i++) {
            assertThatThrownBy(() -> otpService.verificarOtp(testUser, Constants.OTP_TIPO_2FA_LOGIN, "000000"))
                .isInstanceOf(IllegalArgumentException.class);
        }
        CodigoOtp tras = codigoOtpRepository.findById(id).orElseThrow();
        assertThat(tras.getAttempts()).isEqualTo(Constants.OTP_MAX_INTENTOS);
        assertThat(tras.getActiveFlag()).isFalse();
        assertThatThrownBy(() -> otpService.verificarOtp(testUser, Constants.OTP_TIPO_2FA_LOGIN, "000000"))
            .isInstanceOf(IllegalStateException.class);
    }
}
