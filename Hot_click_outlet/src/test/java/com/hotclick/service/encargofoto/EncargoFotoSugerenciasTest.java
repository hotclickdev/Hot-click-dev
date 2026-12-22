package com.hotclick.service.encargofoto;

import com.hotclick.dto.NegocioPublicoDTO;
import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.service.negocio.DirectorioNegociosService;
import com.hotclick.service.publicchat.PublicChatIntentHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Negocios que podrían ofrecer lo de la foto")
class EncargoFotoSugerenciasTest {

    private final DirectorioNegociosService directorio = mock(DirectorioNegociosService.class);
    private final EncargoFotoSugerencias sugerencias = new EncargoFotoSugerencias(
        new EncargoFotoConfig(true, false, 20), directorio, new PublicChatIntentHelper());

    @Test
    @DisplayName("Primero el del producto más cercano, después por categoría; el que no tiene relación no sale")
    void ordena() {
        when(directorio.publicos()).thenReturn(List.of(
            negocio("ferre", "Ferretería Sol", "Herramientas"),
            negocio("casa", "Casa Luna", "Muebles"),
            negocio("arte", "Arte Vivo", "Decoración")));

        assertThat(sugerencias.negocios("mueble verde", List.of(producto("arte"), producto(null))))
            .extracting(NegocioPublicoDTO::slug).containsExactly("arte", "casa");
    }

    @Test
    @DisplayName("Un producto de un negocio que no está en el directorio público no lo hace aparecer")
    void soloPublicos() {
        when(directorio.publicos()).thenReturn(List.of(negocio("casa", "Casa Luna", "Muebles")));

        assertThat(sugerencias.negocios("zzz", List.of(producto("oculto")))).isEmpty();
    }

    @Test
    @DisplayName("Como mucho 6")
    void tope() {
        when(directorio.publicos()).thenReturn(java.util.stream.IntStream.range(0, 10)
            .mapToObj(i -> negocio("n" + i, "Negocio " + i, "Muebles")).toList());

        assertThat(sugerencias.negocios("muebles", List.of())).hasSize(EncargoFotoSugerencias.MAX_SUGERIDOS);
    }

    @Test
    @DisplayName("Avisar a negocios exige los dos interruptores")
    void interruptores() {
        assertThat(new EncargoFotoConfig(false, true, 20).avisarNegocios()).isFalse();
        assertThat(new EncargoFotoConfig(true, true, 20).avisarNegocios()).isTrue();
        assertThat(sugerencias.para("", List.of())).containsEntry("avisarNegocios", false).containsEntry("negocios", List.of());
    }

    private static NegocioPublicoDTO negocio(String slug, String nombre, String categoria) {
        return new NegocioPublicoDTO(slug, nombre, "", categoria, "EMPRENDEDOR", 3);
    }

    private static ProductoContexto producto(String slug) {
        return new ProductoContexto(1L, "P", "S", 1000, null, null, 1, null, null, null, null,
            false, null, null, null, null, null, null, null, slug);
    }
}
