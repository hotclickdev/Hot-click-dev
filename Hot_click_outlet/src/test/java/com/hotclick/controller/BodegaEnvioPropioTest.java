package com.hotclick.controller;

import com.hotclick.model.Bodega;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Envío propio en POST/PUT /api/bodegas: valida la tarifa y no la descarta en silencio. */
class BodegaEnvioPropioTest {

    private static Map<String, String> body(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void activaConTarifa() {
        Bodega b = new Bodega();
        BodegaController.aplicarEnvioPropio(b, body("envioPropio", "true", "envioPropioTarifaCrc", "2500"));
        assertThat(b.getEnvioPropio()).isTrue();
        assertThat(b.getEnvioPropioTarifaCrc()).isEqualTo(2500);
    }

    @Test
    void tarifaConEnvioPropioApagado_es400() {
        Bodega b = new Bodega();
        assertThatThrownBy(() -> BodegaController.aplicarEnvioPropio(b, body("envioPropioTarifaCrc", "2500")))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Activá el envío propio");
        assertThatThrownBy(() -> BodegaController.aplicarEnvioPropio(b, body("envioPropio", "false", "envioPropioTarifaCrc", "100")))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(b.getEnvioPropioTarifaCrc()).isZero();
    }

    @Test
    void apagarDejaLaTarifaEnCero() {
        Bodega b = new Bodega();
        b.setEnvioPropio(true); b.setEnvioPropioTarifaCrc(3000);
        BodegaController.aplicarEnvioPropio(b, body("envioPropio", "false"));
        assertThat(b.getEnvioPropio()).isFalse();
        assertThat(b.getEnvioPropioTarifaCrc()).isZero();
    }

    @Test
    void tarifaCeroConApagado_sePermite() {
        Bodega b = new Bodega();
        BodegaController.aplicarEnvioPropio(b, body("envioPropio", "false", "envioPropioTarifaCrc", "0"));
        assertThat(b.getEnvioPropio()).isFalse();
    }

    @Test
    void tarifaInvalida_es400() {
        Bodega b = new Bodega();
        assertThatThrownBy(() -> BodegaController.aplicarEnvioPropio(b, body("envioPropio", "true", "envioPropioTarifaCrc", "12.5")))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
