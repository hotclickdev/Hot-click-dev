package com.hotclick.integration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Seguimiento de Seguridad: el catch genérico de las subidas (500) no devuelve e.getMessage() cruda.
 * La respuesta pasa por ErrorPublico y el log conserva la traza completa.
 */
@DisplayName("[Seguridad] Subidas con error interno: 500 con mensaje público y traza en el log")
class MensajesPublicosSubidaImagenesTest extends BaseIntegrationTest {

    private static final String SQL_INTERNO = "could not execute statement [SELECT * FROM hot_click_secreto] SQL [x]";
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D};

    private static ListAppender<ILoggingEvent> escuchar(Class<?> clase) {
        ListAppender<ILoggingEvent> a = new ListAppender<>();
        a.start();
        ((Logger) LoggerFactory.getLogger(clase)).addAppender(a);
        return a;
    }

    private static boolean huboTraza(ListAppender<ILoggingEvent> logs) {
        return logs.list.stream().anyMatch(e -> e.getThrowableProxy() != null);
    }

    @Test
    @DisplayName("Encargos públicos: la subida con error interno responde 500 genérico y registra la traza")
    void encargo_errorInterno_respuestaPublicaYLogConTraza() throws Exception {
        ListAppender<ILoggingEvent> logs = escuchar(com.hotclick.controller.EncargoPublicController.class);
        doThrow(new RuntimeException(SQL_INTERNO))
            .when(supabaseStorageService).subirImagenPrivada(any(), anyString());

        String body = mockMvc.perform(multipart("/api/public/encargos/imagenes")
                .file(new MockMultipartFile("file", "f.png", "image/png", PNG)))
            .andExpect(status().isInternalServerError())
            .andReturn().getResponse().getContentAsString();

        assertFalse(body.toLowerCase().contains("sql") || body.contains("hot_click_secreto"), body);
        assertTrue(body.contains(com.hotclick.utils.ErrorPublico.GENERICO), body);
        assertTrue(huboTraza(logs), "el log debe conservar la traza completa");
    }

    @Test
    @DisplayName("Tickets de soporte: la subida con error interno responde 500 genérico y registra la traza")
    void ticket_errorInterno_respuestaPublicaYLogConTraza() throws Exception {
        ListAppender<ILoggingEvent> logs = escuchar(com.hotclick.controller.TicketSoporteController.class);
        doThrow(new RuntimeException(SQL_INTERNO))
            .when(supabaseStorageService).subirImagenPrivada(any(), anyString());

        String body = mockMvc.perform(multipart("/api/soporte/tickets/fotos")
                .file(new MockMultipartFile("file", "f.png", "image/png", PNG))
                .header("Authorization", userToken))
            .andExpect(status().isInternalServerError())
            .andReturn().getResponse().getContentAsString();

        assertFalse(body.toLowerCase().contains("sql") || body.contains("hot_click_secreto"), body);
        assertTrue(body.contains(com.hotclick.utils.ErrorPublico.GENERICO), body);
        assertTrue(huboTraza(logs), "el log debe conservar la traza completa");
    }
}
