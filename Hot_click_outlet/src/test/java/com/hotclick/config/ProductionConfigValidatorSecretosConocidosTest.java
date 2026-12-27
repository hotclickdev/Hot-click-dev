package com.hotclick.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Base64;
import java.util.HexFormat;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Arranque con secretos de firma conocidos: en producción el contexto no arranca y el mensaje nunca lleva el valor;
 * con secretos fuertes o fuera de producción el comportamiento no cambia.
 */
class ProductionConfigValidatorSecretosConocidosTest {

    private static final String CONOCIDO = "your-256-bit-secret";
    private static final String URL_PROD = "https://hotclick.lat";

    /**
     * ApplicationContextRunner lee las variables de entorno del sistema (JWT_SECRET, TOTP_ENCRYPTION_KEY, APP_URL,
     * SPRING_PROFILES_ACTIVE...): CI exporta JWT_SECRET con un valor que está en la lista a propósito. Cada prueba
     * parte de valores vacíos puestos aquí y solo declara lo que necesita, así no depende del entorno de cada máquina.
     */
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ProductionConfigValidator.class)
        .withPropertyValues("app.url=http://localhost:3000", "jwt.secret=", "totp.encryption.key=", "spring.profiles.active=");

    private static String fuerteBase64(long semilla) {
        byte[] b = new byte[48];
        new Random(semilla).nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    private static String fuerteHex(long semilla) {
        byte[] b = new byte[32];
        new Random(semilla).nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    /** Todo el árbol de causas (mensajes) del fallo de arranque, para comprobar que no filtra el valor. */
    private static String mensajes(Throwable t) {
        StringBuilder sb = new StringBuilder();
        for (Throwable c = t; c != null; c = c.getCause()) sb.append(c.getMessage()).append('\n');
        return sb.toString();
    }

    @Test
    @DisplayName("Producción por URL https + secreto JWT conocido: no arranca y el mensaje no incluye el valor")
    void produccionPorUrlConSecretoConocidoNoArranca() {
        runner.withPropertyValues("app.url=" + URL_PROD, "jwt.secret=" + CONOCIDO, "totp.encryption.key=" + fuerteHex(1))
            .run(ctx -> {
                assertThat(ctx).hasFailed();
                String m = mensajes(ctx.getStartupFailure());
                assertThat(m).contains("secreto JWT demasiado conocido");
                assertThat(m).doesNotContain(CONOCIDO).doesNotContain(SecretosConocidos.huella(CONOCIDO));
            });
    }

    @Test
    @DisplayName("Perfil prod con http y secreto de baja entropía: no arranca")
    void perfilProdConSecretoDeBajaEntropiaNoArranca() {
        String debil = "a".repeat(64);
        runner.withInitializer(c -> c.getEnvironment().addActiveProfile("prod"))
            .withPropertyValues("app.url=http://interno.local", "jwt.secret=" + debil, "totp.encryption.key=" + fuerteHex(2))
            .run(ctx -> {
                assertThat(ctx).hasFailed();
                String m = mensajes(ctx.getStartupFailure());
                assertThat(m).contains("secreto JWT demasiado predecible");
                assertThat(m).doesNotContain(debil);
            });
    }

    @Test
    @DisplayName("Producción con TOTP_ENCRYPTION_KEY conocida o predecible: no arranca sin mostrar el valor")
    void produccionConTotpDebilNoArranca() {
        String debil = "0".repeat(64);
        runner.withPropertyValues("app.url=" + URL_PROD, "jwt.secret=" + fuerteBase64(3), "totp.encryption.key=" + debil)
            .run(ctx -> {
                assertThat(ctx).hasFailed();
                String m = mensajes(ctx.getStartupFailure());
                assertThat(m).contains("TOTP_ENCRYPTION_KEY demasiado predecible");
                assertThat(m).doesNotContain(debil);
            });
    }

    @Test
    @DisplayName("Producción con secretos fuertes: arranca igual que antes")
    void produccionConSecretosFuertesArranca() {
        runner.withPropertyValues("app.url=" + URL_PROD, "jwt.secret=" + fuerteBase64(4), "totp.encryption.key=" + fuerteHex(5))
            .run(ctx -> assertThat(ctx).hasNotFailed().hasSingleBean(ProductionConfigValidator.class));
    }

    @Test
    @DisplayName("Fuera de producción (localhost, sin perfil prod) el secreto de dev conocido no corta el arranque")
    void fueraDeProduccionNoCambia() {
        runner.withPropertyValues("app.url=http://localhost:3000", "jwt.secret=" + CONOCIDO, "totp.encryption.key=")
            .run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    @DisplayName("Sin JWT_SECRET definido no lo trata este check (queda el criterio previo del validador)")
    void sinSecretoNoLoTrataEsteCheck() {
        runner.withPropertyValues("app.url=" + URL_PROD, "jwt.secret=", "totp.encryption.key=")
            .run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    @DisplayName("Los mensajes de problemasSecretosFirma nombran la variable y el motivo, nunca el valor")
    void mensajesSinElValor() {
        var problemas = ProductionConfigValidator.problemasSecretosFirma(CONOCIDO, "1".repeat(64));
        assertThat(problemas).hasSize(2);
        String todo = String.join(" | ", problemas);
        assertThat(todo).contains("JWT_SECRET").contains("TOTP_ENCRYPTION_KEY")
            .doesNotContain(CONOCIDO).doesNotContain("1".repeat(8));
        assertThat(ProductionConfigValidator.problemasSecretosFirma(fuerteBase64(6), fuerteHex(7))).isEmpty();
        assertThat(ProductionConfigValidator.problemasSecretosFirma(null, "")).isEmpty();
    }
}
