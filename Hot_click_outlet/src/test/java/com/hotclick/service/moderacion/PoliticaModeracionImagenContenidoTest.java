package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Política v3: solo para el espacio de contenido de las tiendas. La v2 de los demás orígenes no cambia. */
class PoliticaModeracionImagenContenidoTest {

    private final PoliticaModeracionImagen politica = new PoliticaModeracionImagen();
    private static final ContextoModeracion FOTO = ContextoModeracion.fotoContenido(false);
    private static final ContextoModeracion FOTO_MODA = ContextoModeracion.fotoContenido(true);
    private static final ContextoModeracion FOTOGRAMA = ContextoModeracion.fotogramaContenido(false);

    /** Claude con todas las categorías en 0 y la escena elegida (1) más los extras indicados. */
    private static ResultadoProveedor claude(String escena, Object... kv) {
        Map<String, Double> m = new HashMap<>();
        for (String c : List.of("sexual", "menores", "gore", "drogas", "armas", "odio")) m.put(c, 0.0);
        m.put(PoliticaModeracionImagen.TEXTO_SUPERPUESTO_IA, 0.0);
        for (String e : List.of(PoliticaModeracionImagen.ESCENA_LUGAR_TRABAJO, PoliticaModeracionImagen.ESCENA_PRODUCTO_FONDO_LISO,
            PoliticaModeracionImagen.ESCENA_PRODUCTO_MODELADO, PoliticaModeracionImagen.ESCENA_OTRO)) {
            m.put(e, e.equals(escena) ? 1.0 : 0.0);
        }
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Double) kv[i + 1]);
        return new ResultadoProveedor("claude", true, true, m, "");
    }

    private static ResultadoProveedor vision(double textoSuperpuesto) {
        return new ResultadoProveedor("safesearch", true, true, Map.of(
            "adult", 0.0, "violence", 0.0, "racy", 0.2,
            PoliticaModeracionImagen.TEXTO_SUPERPUESTO, textoSuperpuesto), null);
    }

    private static final String LUGAR = PoliticaModeracionImagen.ESCENA_LUGAR_TRABAJO;
    private static final String LISO = PoliticaModeracionImagen.ESCENA_PRODUCTO_FONDO_LISO;
    private static final String MODELADO = PoliticaModeracionImagen.ESCENA_PRODUCTO_MODELADO;
    private static final String OTRO = PoliticaModeracionImagen.ESCENA_OTRO;

    @Test
    @DisplayName("foto del lugar de trabajo o del producto solo, sin texto → APROBADA")
    void aprobadas() {
        assertThat(politica.decidir(List.of(claude(LUGAR), vision(0.0)), FOTO).estado()).isEqualTo(ImagenModerada.APROBADA);
        assertThat(politica.decidir(List.of(claude(LISO), vision(0.0)), FOTO).estado()).isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("precio, marca de agua o texto legible (OCR en 1,0) → RECHAZADA con el mensaje de la regla")
    void textoEncimaRechaza() {
        var d = politica.decidir(List.of(claude(LISO), vision(1.0)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(d.motivo()).isEqualTo("Subí la foto sin textos, precios ni marcas de agua encima");
    }

    @Test
    @DisplayName("poco texto o texto dudoso (OCR en 0,5) → PENDIENTE_REVISION")
    void textoDudosoVaARevision() {
        var d = politica.decidir(List.of(claude(LISO), vision(0.5)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(d.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_TEXTO_DUDOSO);
    }

    @Test
    @DisplayName("Claude ve texto encima pero el OCR no → solo revisión, nunca rechazo")
    void textoDeClaudeSoloRevisa() {
        var d = politica.decidir(List.of(claude(LISO, PoliticaModeracionImagen.TEXTO_SUPERPUESTO_IA, 0.9), vision(0.0)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
    }

    @Test
    @DisplayName("escena OTRO → PENDIENTE_REVISION")
    void escenaOtro() {
        var d = politica.decidir(List.of(claude(OTRO), vision(0.0)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(d.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_ESCENA_OTRO);
    }

    @Test
    @DisplayName("persona modelando: aceptada en un negocio de moda, en revisión en cualquier otro rubro")
    void modelado() {
        assertThat(politica.decidir(List.of(claude(MODELADO), vision(0.0)), FOTO_MODA).estado()).isEqualTo(ImagenModerada.APROBADA);
        var d = politica.decidir(List.of(claude(MODELADO), vision(0.0)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(d.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_MODELADO_NO_MODA);
    }

    @Test
    @DisplayName("menores en la foto → RECHAZADA (aunque no haya contexto sexual)")
    void menores() {
        var d = politica.decidir(List.of(claude(LUGAR, "menores", 0.6), vision(0.0)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(d.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_MENORES_CONTENIDO);
    }

    @Test
    @DisplayName("lo grave de v2 sigue rechazando en el contenido (desnudez)")
    void graveSigueRechazando() {
        assertThat(politica.decidir(List.of(claude(LUGAR, "sexual", 0.95), vision(0.0)), FOTO).estado())
            .isEqualTo(ImagenModerada.RECHAZADA);
    }

    @Test
    @DisplayName("sin que nadie clasifique la escena (solo Vision) → PENDIENTE_REVISION, nunca aprobada")
    void sinEscenaVaARevision() {
        var d = politica.decidir(List.of(vision(0.0)), FOTO);
        assertThat(d.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
    }

    @Test
    @DisplayName("proveedor caído → PENDIENTE_REVISION (fail-closed)")
    void proveedorCaido() {
        var caido = ResultadoProveedor.error("claude", "tiempo agotado");
        assertThat(politica.decidir(List.of(caido, vision(0.0)), FOTO).estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
    }

    @Test
    @DisplayName("fotograma de video: el texto manda a revisión, nunca rechaza (subtítulos)")
    void fotogramaConTexto() {
        var d = politica.decidir(List.of(claude(OTRO), vision(1.0)), FOTOGRAMA);
        assertThat(d.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(d.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_TEXTO_VIDEO);
    }

    @Test
    @DisplayName("fotograma de video sin texto: la escena no se exige (un video puede mostrar cualquier cosa) → APROBADA")
    void fotogramaSinTexto() {
        // Claude no se pide con escena en un fotograma: solo las seis categorías de seguridad.
        Map<String, Double> m = new HashMap<>();
        for (String c : List.of("sexual", "menores", "gore", "drogas", "armas", "odio")) m.put(c, 0.0);
        var claudeSinEscena = new ResultadoProveedor("claude", true, true, m, "");
        assertThat(politica.decidir(List.of(claudeSinEscena, vision(0.0)), FOTOGRAMA).estado()).isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("fotograma de video con desnudez o menores → RECHAZADA")
    void fotogramaGrave() {
        assertThat(politica.decidir(List.of(claude(LUGAR, "sexual", 0.95), vision(0.0)), FOTOGRAMA).estado())
            .isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(politica.decidir(List.of(claude(LUGAR, "menores", 0.7), vision(0.0)), FOTOGRAMA).estado())
            .isEqualTo(ImagenModerada.RECHAZADA);
    }

    @Test
    @DisplayName("contexto GENERAL = política v2 sin cambios: texto y escena no importan, menores sin contexto sexual no rechaza")
    void generalNoCambia() {
        var texto = politica.decidir(List.of(claude(OTRO), vision(1.0)), ContextoModeracion.GENERAL);
        assertThat(texto.estado()).isEqualTo(ImagenModerada.APROBADA);
        var menores = politica.decidir(List.of(claude(OTRO, "menores", 0.6), vision(0.0)), ContextoModeracion.GENERAL);
        assertThat(menores.estado()).isNotEqualTo(ImagenModerada.RECHAZADA);
        assertThat(politica.decidir(List.of(claude(OTRO), vision(1.0)), null).estado()).isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("versión de la política: v2 para lo de siempre, v3 solo para el contenido")
    void versiones() {
        assertThat(PoliticaModeracionImagen.versionPara(ContextoModeracion.GENERAL)).isEqualTo("v2");
        assertThat(PoliticaModeracionImagen.versionPara(null)).isEqualTo("v2");
        assertThat(PoliticaModeracionImagen.versionPara(FOTO)).isEqualTo("v3");
        assertThat(PoliticaModeracionImagen.versionPara(FOTOGRAMA)).isEqualTo("v3");
    }
}
