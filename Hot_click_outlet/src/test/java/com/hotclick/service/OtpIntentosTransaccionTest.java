package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * N4: el tope de 5 intentos del código de correo solo se guarda si la transacción del llamador tampoco se revierte
 * con el error de código. Estos dos métodos abren su propia transacción y envuelven a {@code verificarOtp}.
 */
@DisplayName("Intentos de OTP: los llamadores con transacción propia no revierten el conteo")
class OtpIntentosTransaccionTest {

    private static void exigeNoRollback(Class<?> clase, String metodo) {
        Method m = Arrays.stream(clase.getDeclaredMethods()).filter(x -> x.getName().equals(metodo)).findFirst().orElseThrow();
        Transactional t = m.getAnnotation(Transactional.class);
        assertThat(t).isNotNull();
        assertThat(t.noRollbackFor()).contains(IllegalStateException.class, IllegalArgumentException.class);
    }

    @Test
    @DisplayName("PasswordResetService.verificarCodigo")
    void recuperarContrasena() {
        exigeNoRollback(PasswordResetService.class, "verificarCodigo");
    }

    @Test
    @DisplayName("EmailVerificationService.verificarYRegistrar")
    void registro() {
        exigeNoRollback(EmailVerificationService.class, "verificarYRegistrar");
    }
}
