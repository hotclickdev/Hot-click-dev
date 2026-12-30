package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("S-018: cobros de prueba liquidables solo en simulación local (con candado)")
class OnvoCobrosPruebaLiquidablesTest {

    private OnvoService servicio(boolean propiedad, String llave, String... perfiles) {
        OnvoService s = new OnvoService(new RestTemplate());
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles);
        ReflectionTestUtils.setField(s, "environment", env);
        ReflectionTestUtils.setField(s, "simCobrosPruebaLiquidables", propiedad);
        ReflectionTestUtils.setField(s, "secretKey", llave);
        return s;
    }

    @Test
    @DisplayName("con perfil sim+dev, propiedad y llave de prueba: sí")
    void simulacionLocal() {
        assertThat(servicio(true, "onvo_test_abc", "sim", "dev").cobrosDePruebaLiquidables()).isTrue();
    }

    @Test
    @DisplayName("por defecto (propiedad apagada): no")
    void apagadaPorDefecto() {
        assertThat(servicio(false, "onvo_test_abc", "sim", "dev").cobrosDePruebaLiquidables()).isFalse();
    }

    @Test
    @DisplayName("sin perfil sim: no, aunque la propiedad esté encendida")
    void sinPerfilSim() {
        assertThat(servicio(true, "onvo_test_abc", "dev").cobrosDePruebaLiquidables()).isFalse();
    }

    @Test
    @DisplayName("con prod, production o staging: nunca")
    void nuncaEnProduccionNiStaging() {
        assertThat(servicio(true, "onvo_test_abc", "sim", "dev", "prod").cobrosDePruebaLiquidables()).isFalse();
        assertThat(servicio(true, "onvo_test_abc", "sim", "dev", "Production").cobrosDePruebaLiquidables()).isFalse();
        assertThat(servicio(true, "onvo_test_abc", "sim", "dev", "staging").cobrosDePruebaLiquidables()).isFalse();
    }

    @Test
    @DisplayName("con llave live: nunca")
    void nuncaConLlaveLive() {
        assertThat(servicio(true, "onvo_live_abc", "sim", "dev").cobrosDePruebaLiquidables()).isFalse();
    }
}
