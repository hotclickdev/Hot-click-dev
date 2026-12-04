package com.hotclick.controller;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.ImageModerationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** D1: un producto con foto sin aprobar no se oculta: se ve con la imagen "en revisión". */
class ImagenPublicaControllerTest {

    private static final String UUID = "123e4567-e89b-12d3-a456-426614174000";

    private final ImageModerationService moderacion = mock(ImageModerationService.class);
    private final ImagenPublicaController controller = new ImagenPublicaController(moderacion);

    private ImagenModerada fila(String estado, String url) {
        ImagenModerada f = new ImagenModerada();
        f.setUuid(UUID);
        f.setEstado(estado);
        f.setUrlPublica(url);
        return f;
    }

    @Test
    @DisplayName("pendiente o rechazada → dibujo 'Foto en revisión', nunca los bytes reales")
    void enRevision() {
        when(moderacion.porUuid(UUID)).thenReturn(Optional.of(fila(ImagenModerada.PENDIENTE_REVISION, null)));
        var r = controller.ver(UUID);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getHeaders().getContentType()).hasToString("image/svg+xml");
        assertThat(new String(r.getBody())).contains("Foto en revisión");

        when(moderacion.porUuid(UUID)).thenReturn(Optional.of(fila(ImagenModerada.RECHAZADA, null)));
        assertThat(new String(controller.ver(UUID).getBody())).contains("Foto en revisión");
    }

    @Test
    @DisplayName("aprobada → redirige a la URL pública")
    void aprobada() {
        when(moderacion.porUuid(UUID)).thenReturn(Optional.of(fila(ImagenModerada.APROBADA, "https://cdn.test/p/a.jpg")));
        var r = controller.ver(UUID);
        assertThat(r.getStatusCode().value()).isEqualTo(302);
        assertThat(r.getHeaders().getLocation()).hasToString("https://cdn.test/p/a.jpg");
    }

    @Test
    @DisplayName("uuid inválido o inexistente → 404")
    void noExiste() {
        when(moderacion.porUuid(UUID)).thenReturn(Optional.empty());
        assertThat(controller.ver(UUID).getStatusCode().value()).isEqualTo(404);
        assertThat(controller.ver("../etc").getStatusCode().value()).isEqualTo(404);
    }
}
