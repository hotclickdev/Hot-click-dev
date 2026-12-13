package com.hotclick.service.onvo;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class OnvoApiBaseTest {

    private static final String LOCAL = "http://localhost:9099/v1";

    private static MockEnvironment entorno(String... perfiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles);
        return env;
    }

    @Test
    void sinConfiguracionUsaLaApiOficial() {
        assertThat(OnvoApiBase.resolver(null, entorno("dev", "sim"))).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver("  ", entorno("dev", "sim"))).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.PRODUCCION).isEqualTo("https://api.onvopay.com/v1");
    }

    @Test
    void conPerfilSimYDevAceptaUnServidorLocal() {
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("dev", "sim"))).isEqualTo(LOCAL);
        assertThat(OnvoApiBase.resolver("http://127.0.0.1:9099/v1/", entorno("test", "sim"))).isEqualTo("http://127.0.0.1:9099/v1");
        assertThat(OnvoApiBase.resolver("http://[::1]:9099/v1", entorno("dev", "sim"))).isEqualTo("http://[::1]:9099/v1");
    }

    @Test
    void sinPerfilSimSeIgnora() {
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("dev"))).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver(LOCAL, entorno())).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver(LOCAL, null)).isEqualTo(OnvoApiBase.PRODUCCION);
    }

    @Test
    void sinDevNiTestSeIgnoraAunqueHayaSim() {
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("sim"))).isEqualTo(OnvoApiBase.PRODUCCION);
    }

    @Test
    void conCualquierPerfilProductivoSeIgnora() {
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("dev", "sim", "prod"))).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("dev", "sim", "production"))).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("dev", "sim", "PROD"))).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver(LOCAL, entorno("dev", "sim", "Production"))).isEqualTo(OnvoApiBase.PRODUCCION);
    }

    @Test
    void unDestinoQueNoEsLocalNuncaRecibeLaLlave() {
        MockEnvironment env = entorno("dev", "sim");
        assertThat(OnvoApiBase.resolver("https://api.ejemplo.net/v1", env)).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver("http://localhost.ejemplo.net/v1", env)).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver("http://usuario@localhost:9099/v1", env)).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver("ftp://localhost/v1", env)).isEqualTo(OnvoApiBase.PRODUCCION);
        assertThat(OnvoApiBase.resolver("no es una url", env)).isEqualTo(OnvoApiBase.PRODUCCION);
    }

    @Test
    void laBaseOficialConBarraFinalSigueSiendoLaOficial() {
        assertThat(OnvoApiBase.resolver("https://api.onvopay.com/v1/", entorno("prod"))).isEqualTo(OnvoApiBase.PRODUCCION);
    }
}
