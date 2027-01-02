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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Un código de la app vale una sola vez, también con peticiones simultáneas que cargaron la cuenta antes de usarlo. */
@DisplayName("[2FA] el mismo código de la app se acepta una sola vez")
class TwoFactorServiceReusoConcurrenteTest extends BaseIntegrationTest {

    @Autowired private TwoFactorService twoFactorService;
    @Autowired private PlatformTransactionManager transacciones;

    private String codigo;

    @BeforeEach
    void activarApp() throws Exception {
        String semilla = new DefaultSecretGenerator().generate();
        testUser.addMethod(Constants.METODO_2FA_TOTP);
        testUser.setTwoFactorSecret(twoFactorService.encryptForStorage(semilla));
        testUser = usuarioRepository.saveAndFlush(testUser);
        codigo = new DefaultCodeGenerator().generate(semilla, Math.floorDiv(System.currentTimeMillis() / 1000, 30));
    }

    private Usuario cargar() {
        return usuarioRepository.findById(testUser.getId()).orElseThrow();
    }

    private void guardarUso(String otp, LocalDateTime cuando) {
        Usuario u = cargar();
        u.setTotpLastUsedOtp(otp);
        u.setTotpLastUsedAt(cuando);
        usuarioRepository.saveAndFlush(u);
    }

    @Test
    @DisplayName("dos copias de la cuenta cargadas antes: la primera pasa y la segunda no")
    void dosCopiasViejas_soloPasaLaPrimera() {
        Usuario primera = cargar();
        Usuario segunda = cargar();

        assertThat(twoFactorService.verifyCodeWithReplayProtection(primera, codigo)).isTrue();
        assertThat(twoFactorService.verifyCodeWithReplayProtection(segunda, codigo)).isFalse();
    }

    @Test
    @DisplayName("dos hilos con el mismo código y las dos transacciones abiertas: gana uno solo")
    void dosHilos_ganaUnoSolo() throws Exception {
        int hilos = 2;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            CountDownLatch cargadas = new CountDownLatch(hilos);
            List<Future<Boolean>> resultados = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                resultados.add(pool.submit(() -> new TransactionTemplate(transacciones).execute(st -> {
                    Usuario u = cargar();
                    cargadas.countDown();
                    esperar(cargadas);
                    return twoFactorService.verifyCodeWithReplayProtection(u, codigo);
                })));
            }
            List<Boolean> aceptados = new ArrayList<>();
            for (Future<Boolean> f : resultados) aceptados.add(f.get(30, TimeUnit.SECONDS));

            assertThat(aceptados).containsExactlyInAnyOrder(true, false);
            assertThat(cargar().getTotpLastUsedOtp()).isEqualTo(codigo);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void esperar(CountDownLatch cargadas) {
        try {
            assertThat(cargadas.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("dos hilos activan el mismo secreto pendiente: uno solo gana y sus códigos son los que quedan")
    void dosHilosActivarMismoPendiente_ganaUnoSolo() throws Exception {
        String semilla = new DefaultSecretGenerator().generate();
        String pendiente = twoFactorService.encryptForStorage(semilla);
        testUser.setTwoFactorSecret(null);
        testUser.setTwoFactorMethods(null);
        testUser.setRecoveryCodes(null);
        testUser.setTwoFactorPendingSecret(pendiente);
        testUser = usuarioRepository.saveAndFlush(testUser);
        String codigo = new DefaultCodeGenerator().generate(semilla, Math.floorDiv(System.currentTimeMillis() / 1000, 30));

        int hilos = 2;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            CountDownLatch cargadas = new CountDownLatch(hilos);
            java.util.concurrent.atomic.AtomicInteger serie = new java.util.concurrent.atomic.AtomicInteger();
            List<Future<String>> resultados = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                resultados.add(pool.submit(() -> new TransactionTemplate(transacciones).execute(st -> {
                    Usuario u = cargar();
                    cargadas.countDown();
                    esperar(cargadas);
                    String codigos = "[\"codigos-hilo-" + serie.incrementAndGet() + "\"]";
                    return twoFactorService.reclamarTotpPendiente(u, codigo, codigos) ? codigos : null;
                })));
            }
            List<String> aceptados = new ArrayList<>();
            for (Future<String> f : resultados) aceptados.add(f.get(30, TimeUnit.SECONDS));
            List<String> ganadores = aceptados.stream().filter(java.util.Objects::nonNull).toList();

            assertThat(ganadores).hasSize(1);
            String codigosDelGanador = ganadores.get(0);
            Usuario tras = cargar();
            assertThat(tras.getTwoFactorPendingSecret()).isNull();
            assertThat(tras.getTwoFactorSecret()).isEqualTo(pendiente);
            assertThat(tras.hasTotpEnabled()).isTrue();
            assertThat(tras.getRecoveryCodes()).isEqualTo(codigosDelGanador);
            assertThat(tras.getTotpLastUsedOtp()).isEqualTo(codigo);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("reclamar sin códigos nuevos conserva los de la fila, no los de la copia leída antes")
    void reclamarSinCodigosNuevos_conservaLosDeLaFila() {
        testUser.setRecoveryCodes("[\"a\",\"b\"]");
        testUser.setTwoFactorPendingSecret("pendiente-fict");
        testUser = usuarioRepository.saveAndFlush(testUser);
        Usuario vieja = cargar();
        // Otra petición gasta un código después de esa lectura.
        assertThat(usuarioRepository.consumirCodigoRecuperacion(testUser.getId(), "[\"a\",\"b\"]", "[\"b\"]"))
            .isEqualTo(1);

        assertThat(twoFactorService.reclamarTotpPendiente(vieja, codigo, null)).isTrue();

        assertThat(cargar().getRecoveryCodes()).isEqualTo("[\"b\"]");
    }

    @Test
    @DisplayName("mismo código dentro de la ventana: rechazado, sin renovar la hora de uso")
    void dentroDeLaVentana_rechaza() {
        LocalDateTime uso = LocalDateTime.now(Constants.ZONA_CR).minusSeconds(30).withNano(0);
        guardarUso(codigo, uso);

        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isFalse();
        assertThat(cargar().getTotpLastUsedAt()).isEqualTo(uso);
    }

    @Test
    @DisplayName("mismo código pasada la ventana, u otro código reciente: aceptado como antes")
    void fueraDeLaVentanaOConOtroCodigo_acepta() {
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        guardarUso(codigo, ahora.minusSeconds(Constants.TOTP_REPLAY_WINDOW_SECONDS + 5));
        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isTrue();

        // Posterior al uso de arriba: el registro del último código usado no retrocede al guardar la cuenta.
        guardarUso("000000".equals(codigo) ? "111111" : "000000", ahora.plusSeconds(5));
        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isTrue();
    }

    @Test
    @DisplayName("guardar después la cuenta ya verificada no borra el registro del código usado")
    void guardarLaCuentaDespues_noReabreElCodigo() {
        Usuario u = cargar();
        assertThat(twoFactorService.verifyCodeWithReplayProtection(u, codigo)).isTrue();
        usuarioRepository.saveAndFlush(u);

        assertThat(twoFactorService.verifyCodeWithReplayProtection(cargar(), codigo)).isFalse();
    }
}
