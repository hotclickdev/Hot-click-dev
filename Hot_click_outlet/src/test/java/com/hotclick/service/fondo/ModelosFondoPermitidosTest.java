package com.hotclick.service.fondo;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Licencia de los modelos: el botón "Fondo blanco" solo puede usar u2net (Apache-2.0). isnet queda en la lista
 * para cambiar por configuración con permiso escrito; el default de rembg (bria-rmbg) nunca.
 */
class ModelosFondoPermitidosTest {

    @Test
    void soloU2netEIsnetEstanPermitidos() {
        assertThat(ModelosFondoPermitidos.PERMITIDOS).containsExactlyInAnyOrder("u2net", "isnet-general-use");
        assertThat(ModelosFondoPermitidos.normalizar(" U2NET ")).isEqualTo("u2net");
    }

    @Test
    void rechazaElDefaultDeRembgYModelosSinLicenciaLimpia() {
        for (String malo : new String[]{null, "", " ", "bria-rmbg", "silueta", "u2netp", "birefnet-general",
            "birefnet-general-lite", "u2net_human_seg", "sam"}) {
            assertThat(ModelosFondoPermitidos.permitido(malo)).as(String.valueOf(malo)).isFalse();
        }
    }

    @Test
    void laConfiguracionPorDefectoEsU2netYApagada() throws IOException {
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            assertThat(in).isNotNull();
            p.load(in);
        }
        assertThat(p.getProperty("hotclick.fondo-blanco.modelo")).isEqualTo("${FONDO_BLANCO_MODELO:u2net}");
        assertThat(p.getProperty("hotclick.fondo-blanco.enabled")).isEqualTo("${FONDO_BLANCO_ENABLED:false}");
    }

    @Test
    void elSidecarPasaU2netExplicitoYNoPublicaPuerto() throws IOException {
        String dockerfile = Files.readString(Path.of("fondo-blanco", "Dockerfile"));
        assertThat(dockerfile).contains("ARG FONDO_MODELO=u2net").doesNotContain("bria");

        String compose = Files.readString(Path.of("docker-compose.lightsail.yml"));
        int inicio = compose.indexOf("\n  fondo:");
        assertThat(inicio).as("servicio fondo en docker-compose.lightsail.yml").isPositive();
        int fin = compose.indexOf("\nvolumes:", inicio);
        String fondo = compose.substring(inicio, fin < 0 ? compose.length() : fin);
        assertThat(fondo)
            .contains("profiles: [\"fondo-blanco\"]")
            .contains("FONDO_MODELO: u2net")
            .contains("cpus: 1.0")
            .contains("mem_limit: 1536m")
            .doesNotContain("ports:")
            .doesNotContain("bria");

        String servidor = Files.readString(Path.of("fondo-blanco", "servidor.py"));
        assertThat(servidor).contains("MODELOS_PERMITIDOS = frozenset({\"u2net\", \"isnet-general-use\"})");
        String requisitos = Files.readString(Path.of("fondo-blanco", "requirements.txt"));
        assertThat(requisitos).containsPattern("(?m)^rembg==[0-9]+[.][0-9]+[.][0-9]+\\r?$");
    }
}
