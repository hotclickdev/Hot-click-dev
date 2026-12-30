package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** M1: el tope multipart de 30 MB sigue valiendo en todas las rutas salvo la del video, también con largo desconocido. */
@DisplayName("Multipart: 30 MB en general, 60 MB solo para el video, y 413 si el largo es desconocido")
@TestPropertySource(properties = "hotclick.contenido.enabled=true")
class ContenidoMultipartLimiteTest extends BaseIntegrationTest {

    private static final MockMultipartFile ARCHIVO = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1});
    private static final String OTRA_RUTA = "/api/productos/imagen";
    private static final String RUTA_VIDEO = "/api/vendedor/contenido/video";
    private static final String TREINTA_Y_UN_MB = String.valueOf(31L * 1024 * 1024);
    private static final String CUARENTA_MB = String.valueOf(40L * 1024 * 1024);

    @Test
    @DisplayName("una subida chunked (largo desconocido) a otra ruta da 413 aunque no haya sesión")
    void chunkedEnOtraRuta() throws Exception {
        mockMvc.perform(multipart(OTRA_RUTA).file(ARCHIVO).header("Transfer-Encoding", "chunked"))
            .andExpect(status().isPayloadTooLarge());
        mockMvc.perform(multipart("/api/vendedor/contenido/imagen").file(ARCHIVO).header("Transfer-Encoding", "chunked"))
            .andExpect(status().isPayloadTooLarge());
    }

    @Test
    @DisplayName("más de 30 MB declarados en otra ruta da 413; la ruta del video admite hasta 60 MB (pasa el filtro)")
    void contentLength() throws Exception {
        mockMvc.perform(multipart(OTRA_RUTA).file(ARCHIVO).header("Content-Length", TREINTA_Y_UN_MB))
            .andExpect(status().isPayloadTooLarge());
        // 40 MB al video: el filtro lo deja pasar (después responde la seguridad: sin sesión no es 413).
        int estado = mockMvc.perform(multipart(RUTA_VIDEO).file(ARCHIVO).header("Content-Length", CUARENTA_MB))
            .andReturn().getResponse().getStatus();
        assertThat(estado).isNotEqualTo(413);
        // Pero 61 MB al video sí se corta.
        mockMvc.perform(multipart(RUTA_VIDEO).file(ARCHIVO).header("Content-Length", String.valueOf(61L * 1024 * 1024)))
            .andExpect(status().isPayloadTooLarge());
    }

    @Test
    @DisplayName("el video tampoco admite largo desconocido, y una ruta parecida pero distinta tiene el tope general")
    void videoChunkedYRutaParecida() throws Exception {
        mockMvc.perform(multipart(RUTA_VIDEO).file(ARCHIVO).header("Transfer-Encoding", "chunked"))
            .andExpect(status().isPayloadTooLarge());
        mockMvc.perform(multipart(RUTA_VIDEO + "x").file(ARCHIVO).header("Content-Length", CUARENTA_MB))
            .andExpect(status().isPayloadTooLarge());
    }
}
