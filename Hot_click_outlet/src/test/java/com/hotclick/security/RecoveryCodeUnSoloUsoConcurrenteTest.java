package com.hotclick.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.AuthResponse;
import com.hotclick.integration.BaseIntegrationTest;
import com.hotclick.model.Usuario;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.auth.ClerkSyncService;
import com.hotclick.utils.Constants;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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

/** Un código de recuperación vale una sola vez, también con peticiones simultáneas que leyeron la lista antes de gastarlo. */
@DisplayName("[2FA] el mismo código de recuperación se acepta una sola vez")
class RecoveryCodeUnSoloUsoConcurrenteTest extends BaseIntegrationTest {

    private static final String CODIGO_A = "ABCDE-12345";
    private static final String CODIGO_B = "FGHIJ-67890";

    @Autowired private TwoFactorService twoFactorService;
    @Autowired private PlatformTransactionManager transacciones;
    @Autowired private ClerkSyncService clerkSyncService;
    @Autowired private ObjectMapper mapper;

    @BeforeEach
    void activarConDosCodigos() {
        testUser.setTwoFactorEnabled(true);
        testUser.addMethod(Constants.METODO_2FA_TOTP);
        testUser.setTwoFactorSecret(twoFactorService.encryptForStorage(new DefaultSecretGenerator().generate()));
        testUser.setRecoveryCodes(guardarCodigos(CODIGO_A, CODIGO_B));
        testUser = usuarioRepository.saveAndFlush(testUser);
    }

    private String guardarCodigos(String... planos) {
        List<String> hashes = new ArrayList<>();
        for (String p : planos) hashes.add(passwordEncoder.encode(twoFactorService.normalizeRecoveryCode(p)));
        return twoFactorService.codesToJson(hashes);
    }

    private Usuario cargar() {
        return usuarioRepository.findById(testUser.getId()).orElseThrow();
    }

    private int restantes() {
        return twoFactorService.jsonToCodes(cargar().getRecoveryCodes()).size();
    }

    private int verificarLogin(String codigoPlano) throws Exception {
        String tempToken = jwtUtil.generateTempToken(testUser.getCorreo(), testUser.getId());
        return mockMvc.perform(post("/api/auth/2fa/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("tempToken", tempToken, "recoveryCode", codigoPlano))))
            .andReturn().getResponse().getStatus();
    }

    /** Lanza todas las llamadas a la vez (barrera de salida) y devuelve los estados HTTP. */
    private static List<Integer> enParalelo(List<Callable<Integer>> llamadas) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(llamadas.size());
        try {
            CountDownLatch listos = new CountDownLatch(llamadas.size());
            List<Future<Integer>> futuros = new ArrayList<>();
            for (Callable<Integer> llamada : llamadas) {
                futuros.add(pool.submit(() -> {
                    listos.countDown();
                    assertThat(listos.await(10, TimeUnit.SECONDS)).isTrue();
                    return llamada.call();
                }));
            }
            List<Integer> estados = new ArrayList<>();
            for (Future<Integer> f : futuros) estados.add(f.get(60, TimeUnit.SECONDS));
            return estados;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("servicio: dos copias de la cuenta leídas antes, la primera gasta el código y la segunda no")
    void dosCopiasViejas_soloGastaLaPrimera() {
        Usuario primera = cargar();
        Usuario segunda = cargar();
        List<String> sinElPrimero = new ArrayList<>(twoFactorService.jsonToCodes(primera.getRecoveryCodes()));
        sinElPrimero.remove(0);

        assertThat(twoFactorService.consumeRecoveryCode(primera, sinElPrimero)).isTrue();
        assertThat(twoFactorService.consumeRecoveryCode(segunda, sinElPrimero)).isFalse();
        assertThat(restantes()).isEqualTo(1);
    }

    @Test
    @DisplayName("servicio: dos hilos con las transacciones abiertas y la misma lista, gana uno solo")
    void dosHilos_ganaUnoSolo() throws Exception {
        int hilos = 2;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            CountDownLatch cargadas = new CountDownLatch(hilos);
            List<Future<Boolean>> resultados = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                resultados.add(pool.submit(() -> new TransactionTemplate(transacciones).execute(st -> {
                    Usuario u = cargar();
                    List<String> sinElPrimero = new ArrayList<>(twoFactorService.jsonToCodes(u.getRecoveryCodes()));
                    sinElPrimero.remove(0);
                    cargadas.countDown();
                    try {
                        assertThat(cargadas.await(10, TimeUnit.SECONDS)).isTrue();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    return twoFactorService.consumeRecoveryCode(u, sinElPrimero);
                })));
            }
            List<Boolean> aceptados = new ArrayList<>();
            for (Future<Boolean> f : resultados) aceptados.add(f.get(30, TimeUnit.SECONDS));

            assertThat(aceptados).containsExactlyInAnyOrder(true, false);
            assertThat(restantes()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("servicio: guardar después la cuenta ya verificada no devuelve el código gastado")
    void guardarLaCuentaDespues_noReabreElCodigo() {
        Usuario u = cargar();
        List<String> sinElPrimero = new ArrayList<>(twoFactorService.jsonToCodes(u.getRecoveryCodes()));
        sinElPrimero.remove(0);
        assertThat(twoFactorService.consumeRecoveryCode(u, sinElPrimero)).isTrue();
        usuarioRepository.saveAndFlush(u);

        assertThat(restantes()).isEqualTo(1);
    }

    @Test
    @DisplayName("servicio: sin lista guardada no hay nada que gastar")
    void sinLista_noGasta() {
        Usuario u = cargar();
        u.setRecoveryCodes(null);
        assertThat(twoFactorService.consumeRecoveryCode(u, List.of())).isFalse();
    }

    @Test
    @DisplayName("login: dos peticiones simultáneas con el mismo código, una entra (200) y la otra recibe 401")
    void login_mismoCodigoEnParalelo_unaSolaEntra() throws Exception {
        List<Integer> estados = enParalelo(List.of(() -> verificarLogin(CODIGO_A), () -> verificarLogin(CODIGO_A)));

        assertThat(estados).containsExactlyInAnyOrder(200, 401);
        assertThat(restantes()).isEqualTo(1);
        assertThat(verificarLogin(CODIGO_A)).isEqualTo(401);
    }

    @Test
    @DisplayName("login: el código gastado ya no sirve, uno distinto sí y uno inventado da 401")
    void login_codigoGastadoNoVuelve() throws Exception {
        assertThat(verificarLogin(CODIGO_A)).isEqualTo(200);
        assertThat(verificarLogin(CODIGO_A)).isEqualTo(401);
        assertThat(verificarLogin("ZZZZZ-00000")).isEqualTo(401);
        assertThat(verificarLogin(CODIGO_B)).isEqualTo(200);
        assertThat(restantes()).isZero();
    }

    @Test
    @DisplayName("entrar como administrador: dos peticiones simultáneas con el mismo código, una sube a ADMIN y la otra recibe 401")
    void elevar_mismoCodigoEnParalelo_unaSolaSube() throws Exception {
        adminUser.setTwoFactorEnabled(true);
        adminUser.addMethod(Constants.METODO_2FA_TOTP);
        adminUser.setTwoFactorSecret(twoFactorService.encryptForStorage(new DefaultSecretGenerator().generate()));
        adminUser.setRecoveryCodes(guardarCodigos(CODIGO_A, CODIGO_B));
        usuarioRepository.saveAndFlush(adminUser);
        AuthResponse compra = clerkSyncService.sync("user_sim_conc", adminUser.getCorreo(), "Nombre", "Ficticio", "", true);
        assertThat(compra.getCuentaElevada()).isEqualTo(ClerkSyncService.ELEVADA_ADMIN);
        String bearer = "Bearer " + compra.getAccessToken();

        Callable<Integer> elevar = () -> mockMvc.perform(post("/api/auth/elevar/verificar")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("recoveryCode", CODIGO_A))))
            .andReturn().getResponse().getStatus();
        List<Integer> estados = enParalelo(List.of(elevar, elevar));

        assertThat(estados).containsExactlyInAnyOrder(200, 401);
        Usuario admin = usuarioRepository.findById(adminUser.getId()).orElseThrow();
        assertThat(twoFactorService.jsonToCodes(admin.getRecoveryCodes())).hasSize(1);
    }
}
