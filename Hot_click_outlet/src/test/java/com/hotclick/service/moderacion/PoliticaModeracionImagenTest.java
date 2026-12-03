package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PoliticaModeracionImagenTest {

    private final PoliticaModeracionImagen politica = new PoliticaModeracionImagen();

    private static ResultadoProveedor claude(Object... kv) {
        Map<String, Double> m = new HashMap<>();
        for (String c : List.of("sexual", "menores", "gore", "drogas", "armas", "odio")) m.put(c, 0.0);
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Double) kv[i + 1]);
        return new ResultadoProveedor("claude", true, true, m, "");
    }

    private static ResultadoProveedor safe(String adult, String violence, String racy) {
        return new ResultadoProveedor("safesearch", true, true, Map.of(
            "adult", PoliticaModeracionImagen.desdeProbabilidad(adult),
            "violence", PoliticaModeracionImagen.desdeProbabilidad(violence),
            "racy", PoliticaModeracionImagen.desdeProbabilidad(racy)), null);
    }

    private static final ResultadoProveedor SAFE_LIMPIO = safe("VERY_UNLIKELY", "VERY_UNLIKELY", "UNLIKELY");

    @Test
    @DisplayName("claramente segura → APROBADA")
    void segura() {
        var d = politica.decidir(List.of(claude(), SAFE_LIMPIO));
        assertThat(d.estado()).isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("claramente desnudez, drogas o gore → RECHAZADA")
    void rechazos() {
        assertThat(politica.decidir(List.of(claude("sexual", 0.95), SAFE_LIMPIO)).estado()).isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(politica.decidir(List.of(claude("drogas", 0.92), SAFE_LIMPIO)).motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_DROGAS);
        assertThat(politica.decidir(List.of(claude("gore", 0.9), SAFE_LIMPIO)).motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_GORE);
        assertThat(politica.decidir(List.of(claude(), safe("VERY_LIKELY", "VERY_UNLIKELY", "LIKELY"))).estado())
            .isEqualTo(ImagenModerada.RECHAZADA);
    }

    @Test
    @DisplayName("menor + contexto sexual → RECHAZADA con motivo propio")
    void menor() {
        var d = politica.decidir(List.of(claude("menores", 0.6, "sexual", 0.5), SAFE_LIMPIO));
        assertThat(d.estado()).isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(d.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_MENOR);
        // un niño con ropa a la venta, sin contexto sexual, no es problema
        assertThat(politica.decidir(List.of(claude("menores", 0.9), SAFE_LIMPIO)).estado()).isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("duda → PENDIENTE_REVISION; armas u odio nunca se rechazan solas")
    void dudas() {
        assertThat(politica.decidir(List.of(claude("sexual", 0.5), SAFE_LIMPIO)).estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        var armas = politica.decidir(List.of(claude("armas", 0.99), SAFE_LIMPIO));
        assertThat(armas.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(armas.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_ARMAS);
        assertThat(politica.decidir(List.of(claude("odio", 0.99), SAFE_LIMPIO)).estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(politica.decidir(List.of(claude(), safe("POSSIBLE", "VERY_UNLIKELY", "UNLIKELY"))).estado())
            .isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(politica.decidir(List.of(claude(), safe("UNLIKELY", "VERY_UNLIKELY", "LIKELY"))).estado())
            .isEqualTo(ImagenModerada.PENDIENTE_REVISION);
    }

    @Test
    @DisplayName("servicio caído o sin llaves → PENDIENTE_REVISION (fail-closed)")
    void failClosed() {
        assertThat(politica.decidir(List.of(claude(), ResultadoProveedor.error("safesearch", "x"))).estado())
            .isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(politica.decidir(List.of(ResultadoProveedor.sinConfigurar("claude"),
            ResultadoProveedor.sinConfigurar("safesearch"))).motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_SIN_ANALISIS);
        // un proveedor sin llave no cuenta: con el otro limpio se aprueba
        assertThat(politica.decidir(List.of(claude(), ResultadoProveedor.sinConfigurar("safesearch"))).estado())
            .isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("el rechazo gana aunque el otro proveedor haya fallado")
    void rechazoGanaAlError() {
        var d = politica.decidir(List.of(claude("sexual", 0.97), ResultadoProveedor.error("safesearch", "timeout")));
        assertThat(d.estado()).isEqualTo(ImagenModerada.RECHAZADA);
    }
}
