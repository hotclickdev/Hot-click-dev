package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.moderacion.RemoderacionImagenes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /api/admin/imagenes/{id}/archivo: cabeceras de seguridad del archivo de la cola de moderación,
 * en especial Cross-Origin-Resource-Policy: same-origin (el panel admin, same-origin, sigue viendo la imagen).
 */
@DisplayName("[SEGURIDAD] Imágenes admin: cabeceras del endpoint de archivo")
class AdminImagenModeracionArchivoHeadersTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(moderacion.leerArchivo(5L)).thenReturn(new byte[] {1, 2, 3});
        when(moderacion.extensionDe(5L)).thenReturn("jpg");
        AdminImagenModeracionController controller = new AdminImagenModeracionController(
            moderacion, mock(CompanyScope.class), mock(AuditoriaAdminRegistroService.class), mock(RemoderacionImagenes.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void archivoConCabecerasDeSeguridad() throws Exception {
        mockMvc.perform(get("/api/admin/imagenes/5/archivo"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cross-Origin-Resource-Policy", "same-origin"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("Content-Security-Policy", "default-src 'none'"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(content().contentType("image/jpeg"));
    }
}
