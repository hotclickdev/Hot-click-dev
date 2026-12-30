package com.hotclick.integration;

import com.hotclick.model.CodigoOtp;
import com.hotclick.model.TipoOtp;
import com.hotclick.repository.CodigoOtpRepository;
import com.hotclick.repository.TipoOtpRepository;
import com.hotclick.service.OtpService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

/** CONC-09: tope de intentos y uso único del código por correo cuando llegan varias peticiones a la vez. */
@DisplayName("[CONC-09] Código por correo en paralelo: tope de intentos y un solo uso")
class OtpIntentosConcurrentesTest extends BaseIntegrationTest {

    private static final String TIPO = Constants.OTP_TIPO_2FA_LOGIN;
    private static final String CORRECTO = "123456";
    private static final String INCORRECTO = "000000";
    private static final int HILOS = Constants.OTP_MAX_INTENTOS + 1;

    @MockitoSpyBean private CodigoOtpRepository codigos;
    @Autowired private TipoOtpRepository tipos;
    @Autowired private OtpService otpService;

    private Long otpId;

    @BeforeEach
    void plantarCodigo() {
        TipoOtp tipo = tipos.findByNombre(TIPO).orElseGet(() -> {
            TipoOtp t = new TipoOtp();
            t.setNombre(TIPO);
            t.setTiempoExpiracionSeg(300);
            t.setLongitudCodigo(6);
            t.setEstado(1);
            return tipos.saveAndFlush(t);
        });
        CodigoOtp otp = new CodigoOtp();
        otp.setUsuario(testUser);
        otp.setTipoOtp(tipo);
        // Costo mínimo: la comparación corre con la fila bloqueada y no debe acercarse al lock timeout de H2.
        otp.setCodigoHash(new BCryptPasswordEncoder(4).encode(CORRECTO));
        otp.setExpiresAt(LocalDateTime.now(Constants.ZONA_CR).plusMinutes(5));
        otp.setAttempts(0);
        otp.setActiveFlag(true);
        otpId = codigos.saveAndFlush(otp).getIdOtpCode();
    }

    @AfterEach
    void limpiarCodigos() {
        codigos.deleteAll();
    }

    /** Todos leen el código antes de que alguno sume su intento. */
    private void juntarAntesDeSumarIntento(int hilos) {
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(hilos);
        doAnswer(inv -> {
            cita.esperar();
            return HilosEnParalelo.real(inv);
        }).when(codigos).reservarIntento(anyLong(), anyInt());
    }

    private Object verificarYGastar(String codigo) {
        otpService.marcarUsado(otpService.verificarOtp(testUser, TIPO, codigo));
        return "OK";
    }

    @Test
    @DisplayName("protege: con intentos fallidos simultáneos el contador guardado llega al tope, no se pierden sumas")
    void elContadorNoPierdeIntentos() throws Exception {
        juntarAntesDeSumarIntento(HILOS);

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> verificarYGastar(INCORRECTO));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isZero();
        assertThat(codigos.findById(otpId).orElseThrow().getAttempts())
            .isGreaterThanOrEqualTo(Constants.OTP_MAX_INTENTOS);
    }

    @Test
    @DisplayName("agotado el tope con peticiones simultáneas, el código correcto ya no sirve")
    void agotadoElTope_elCorrectoNoSirve() throws Exception {
        juntarAntesDeSumarIntento(HILOS);
        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> verificarYGastar(INCORRECTO));

        assertThat(HilosEnParalelo.de(r, IllegalArgumentException.class)).as("códigos comparados %s", r)
            .isEqualTo(Constants.OTP_MAX_INTENTOS);
        assertThat(codigos.findById(otpId).orElseThrow().getAttempts()).isEqualTo(Constants.OTP_MAX_INTENTOS);
        assertThatThrownBy(() -> verificarYGastar(CORRECTO)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("el código correcto enviado varias veces a la vez se acepta una sola vez")
    void codigoCorrectoEnParalelo_unSoloUso() throws Exception {
        int hilos = 4;
        juntarAntesDeSumarIntento(hilos);

        List<Object> r = HilosEnParalelo.repetir(hilos, () -> verificarYGastar(CORRECTO));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
    }

    @Test
    @DisplayName("protege: en serie, agotado el tope el código correcto ya no sirve")
    void enSerie_agotadoElTope_elCorrectoNoSirve() {
        for (int i = 0; i < Constants.OTP_MAX_INTENTOS; i++) {
            assertThatThrownBy(() -> verificarYGastar(INCORRECTO)).isInstanceOf(IllegalArgumentException.class);
        }

        assertThatThrownBy(() -> verificarYGastar(CORRECTO)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("protege: en serie, el código correcto se acepta una sola vez")
    void enSerie_unSoloUso() {
        verificarYGastar(CORRECTO);

        assertThatThrownBy(() -> verificarYGastar(CORRECTO)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("protege: el código ya verificado se canjea una sola vez (cambio de contraseña)")
    void canjeEnParalelo_unoSolo() throws Exception {
        dejarVerificado();

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> otpService.canjearOtpVerificado(testUser, TIPO, CORRECTO));

        assertThat(r).as("resultados %s", r).containsOnlyOnce(true);
        assertThat(r).filteredOn(Boolean.FALSE::equals).hasSize(HILOS - 1);
    }

    @Test
    @DisplayName("canje: agotado el tope con peticiones simultáneas, el código correcto ya no sirve")
    void canjeAgotadoElTope_elCorrectoNoSirve() throws Exception {
        dejarVerificado();
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(HILOS);
        doAnswer(inv -> {
            cita.esperar();
            return HilosEnParalelo.real(inv);
        }).when(codigos).reservarIntentoCanje(anyLong(), anyInt(), anyInt());

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> otpService.canjearOtpVerificado(testUser, TIPO, INCORRECTO));

        assertThat(r).as("resultados %s", r).containsOnly(false);
        assertThat(codigos.findById(otpId).orElseThrow().getAttempts()).isEqualTo(Constants.OTP_MAX_INTENTOS);
        assertThat(otpService.canjearOtpVerificado(testUser, TIPO, CORRECTO)).isFalse();
    }

    private void dejarVerificado() {
        CodigoOtp otp = codigos.findById(otpId).orElseThrow();
        otp.setUsedAt(LocalDateTime.now(Constants.ZONA_CR));
        otp.setActiveFlag(false);
        codigos.saveAndFlush(otp);
    }
}
