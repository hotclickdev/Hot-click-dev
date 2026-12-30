package com.hotclick.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Base64;
import java.util.Properties;
import java.util.Random;

import static com.hotclick.config.SecretosConocidos.Problema.BAJA_ENTROPIA;
import static com.hotclick.config.SecretosConocidos.Problema.CONOCIDO;
import static org.assertj.core.api.Assertions.assertThat;

/** Lista de secretos de tutorial/ejemplo (por huella SHA-256) y regla de baja entropía. */
class SecretosConocidosTest {

    /** Huella del valor por defecto antiguo de JWT_SECRET (historial del repo) = cadena de tutorial Spring/JJWT. */
    private static final String HUELLA_DEFECTO_ANTIGUO = "2b1fa627178e3424e20ffd0e18b7440c322ad538d3c96aef1e3f60d99951c23c";

    @Test
    @DisplayName("La huella del valor por defecto antiguo de JWT_SECRET (tutorial Spring/JJWT) está en la lista, sin el valor en claro")
    void valorPorDefectoAntiguoEstaEnLaLista() {
        assertThat(SecretosConocidos.esHuellaConocida(HUELLA_DEFECTO_ANTIGUO)).isTrue();
        assertThat(SecretosConocidos.esHuellaConocida("0".repeat(64))).isFalse();
        assertThat(SecretosConocidos.esHuellaConocida(null)).isFalse();
    }

    @Test
    @DisplayName("Frases típicas de ejemplo se rechazan aunque cambien mayúsculas, separadores o espacios")
    void frasesDeEjemploSeRechazanNormalizadas() {
        assertThat(SecretosConocidos.evaluar("your-256-bit-secret")).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("Your_256_Bit_Secret")).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("  My-Secret-Key  ")).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("changeme")).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("ChangeMe")).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("jwt secret")).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("a-string-secret-at-least-256-bits-long")).contains(CONOCIDO);
    }

    @Test
    @DisplayName("Los valores de dev y test del propio repo, y el de CI, están en la lista")
    void valoresDeEjemploDelRepoEstanEnLaLista() throws Exception {
        assertThat(SecretosConocidos.evaluar(leer("/application-dev.properties", "jwt.secret"))).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar(leer("/application-test.properties", "jwt.secret"))).contains(CONOCIDO);
        assertThat(SecretosConocidos.evaluar("test-secret-for-ci-only-not-production")).contains(CONOCIDO);
    }

    @Test
    @DisplayName("Baja entropía: un solo carácter, pocos distintos o bloque repetido")
    void bajaEntropiaSeRechaza() {
        assertThat(SecretosConocidos.evaluar("a".repeat(64))).contains(BAJA_ENTROPIA);
        assertThat(SecretosConocidos.evaluar("0".repeat(64))).contains(BAJA_ENTROPIA);
        assertThat(SecretosConocidos.evaluar("ab".repeat(32))).contains(BAJA_ENTROPIA);
        assertThat(SecretosConocidos.evaluar("secret".repeat(11))).contains(BAJA_ENTROPIA);
        // 11 caracteres distintos (sin periodo): se rechaza por variedad
        assertThat(SecretosConocidos.evaluar("aabbccddeeffgghhiijjkk")).contains(BAJA_ENTROPIA);
        // 12 distintos pero un bloque repetido: se rechaza por periodicidad
        assertThat(SecretosConocidos.evaluar("Zx9!Qm3#Lp7@".repeat(5))).contains(BAJA_ENTROPIA);
    }

    @Test
    @DisplayName("Frontera: exactamente 12 caracteres distintos y sin repetición es aceptable")
    void doceDistintosSinRepeticionSeAcepta() {
        assertThat(SecretosConocidos.DISTINTOS_MINIMOS).isEqualTo(12);
        assertThat(SecretosConocidos.evaluar("abcdefghijkllkjihgfedcba")).isEmpty();
    }

    @Test
    @DisplayName("Secretos fuertes (base64 y hex aleatorios) no se tocan")
    void secretosFuertesSeAceptan() {
        Random azar = new Random(20261227L);
        for (int i = 0; i < 300; i++) {
            byte[] b64 = new byte[48];
            azar.nextBytes(b64);
            assertThat(SecretosConocidos.evaluar(Base64.getEncoder().encodeToString(b64))).isEmpty();

            byte[] hex = new byte[32];
            azar.nextBytes(hex);
            assertThat(SecretosConocidos.evaluar(java.util.HexFormat.of().formatHex(hex))).isEmpty();
        }
    }

    @Test
    @DisplayName("Nulo o en blanco no se evalúa aquí (lo trata el validador)")
    void nuloYBlancoNoSeEvaluan() {
        assertThat(SecretosConocidos.evaluar(null)).isEmpty();
        assertThat(SecretosConocidos.evaluar("")).isEmpty();
        assertThat(SecretosConocidos.evaluar("   ")).isEmpty();
    }

    @Test
    @DisplayName("La huella normaliza igual que el comando de ops: minúsculas y solo [a-z0-9]")
    void huellaNormaliza() {
        assertThat(SecretosConocidos.normalizar("My-Secret_Key!!")).isEqualTo("mysecretkey");
        assertThat(SecretosConocidos.huella("My-Secret_Key!!")).isEqualTo(SecretosConocidos.huella("mysecretkey"));
        assertThat(SecretosConocidos.huella("abc")).hasSize(64).matches("[0-9a-f]{64}");
    }

    private static String leer(String recurso, String clave) throws Exception {
        Properties p = new Properties();
        try (InputStream in = SecretosConocidosTest.class.getResourceAsStream(recurso)) {
            assertThat(in).as("recurso " + recurso).isNotNull();
            p.load(in);
        }
        return p.getProperty(clave);
    }
}
