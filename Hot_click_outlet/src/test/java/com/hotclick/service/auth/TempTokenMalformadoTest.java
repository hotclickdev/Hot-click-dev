package com.hotclick.service.auth;

import com.hotclick.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Un tempToken manipulado en el cuerpo da 4xx limpio en los endpoints públicos que lo reciben. */
@DisplayName("tempToken manipulado → 4xx, nunca 500")
class TempTokenMalformadoTest {

    private JwtUtil jwtUtil;
    private String tokenConZip;
    private String tokenLargo;

    @BeforeEach
    void setUp() throws Exception {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secretKey", "clave-de-prueba-falsa-solo-para-test-0123456789");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream d = new DeflaterOutputStream(out)) {
            d.write("{\"sub\":\"x\"}".getBytes(StandardCharsets.UTF_8));
        }
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        tokenConZip = enc.encodeToString("{\"alg\":\"HS256\",\"zip\":\"DEF\"}".getBytes(StandardCharsets.UTF_8))
            + "." + enc.encodeToString(out.toByteArray()) + "." + enc.encodeToString(new byte[32]);
        tokenLargo = "a".repeat(20_000);
    }

    private AuthTotpVerifyHandler totp() {
        AuthTotpVerifyHandler h = new AuthTotpVerifyHandler();
        ReflectionTestUtils.setField(h, "jwtUtil", jwtUtil);
        return h;
    }

    private AuthEmailOtpHandler email() {
        AuthEmailOtpHandler h = new AuthEmailOtpHandler();
        ReflectionTestUtils.setField(h, "jwtUtil", jwtUtil);
        return h;
    }

    private AuthTenantSwitchHandler tenant() {
        AuthTenantSwitchHandler h = new AuthTenantSwitchHandler();
        ReflectionTestUtils.setField(h, "jwtUtil", jwtUtil);
        return h;
    }

    private static void assert4xx(ResponseEntity<?> r) {
        assertThat(r.getStatusCode().is4xxClientError()).isTrue();
    }

    @Test
    void totp_conZip_y_largo() {
        for (String t : new String[] {tokenConZip, tokenLargo}) {
            assert4xx(totp().verify2FA(Map.of("tempToken", t, "code", "123456"), new MockHttpServletRequest()));
        }
    }

    @Test
    void emailOtp_conZip_y_largo() {
        for (String t : new String[] {tokenConZip, tokenLargo}) {
            assert4xx(email().sendLoginEmailOtp(Map.of("tempToken", t), new MockHttpServletRequest()));
        }
    }

    @Test
    void seleccionarEmpresa_conZip_largo_y_tipo_incorrecto() {
        for (Object t : new Object[] {tokenConZip, tokenLargo, 12345, java.util.List.of("x")}) {
            assert4xx(tenant().seleccionarEmpresa(Map.of("tempToken", t, "empresaId", 3), new MockHttpServletResponse()));
        }
    }
}
