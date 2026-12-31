package com.hotclick.controller;

import com.hotclick.config.GlobalExceptionHandler;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.service.PasswordResetService;
import com.hotclick.service.consola.IpConsentimientoHasher;
import com.hotclick.service.consola.TiendaRapidaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("TiendaRapidaPublicController: POST /api/public/tienda-rapida/{token}")
class TiendaRapidaPublicControllerTest {

    private static final String CUERPO_FELIZ =
        "{\"acepto\":true,\"persona\":\"Ana Perez\",\"cedula\":\"1-1234-0567\","
        + "\"correo\":\"ana@correo.com\",\"telefono\":\"88887777\"}";

    private TiendaRapidaService tiendas;
    private PasswordResetService claves;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        tiendas = mock(TiendaRapidaService.class);
        claves = mock(PasswordResetService.class);
        mvc = MockMvcBuilders.standaloneSetup(new TiendaRapidaPublicController(tiendas,
                mock(ClientIpResolver.class), mock(IpConsentimientoHasher.class), claves))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void sinAceptacion400() throws Exception {
        when(tiendas.aceptar(any(), anyBoolean(), any(), any(), any(), any(), any(), any()))
            .thenThrow(new IllegalArgumentException(
                "Para seguir tenés que aceptar ser el dueño o representante legal del negocio."));
        mvc.perform(post("/api/public/tienda-rapida/token-abc")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"acepto\":false,\"persona\":\"Ana Perez\",\"cedula\":\"1-1234-0567\","
                    + "\"correo\":\"ana@correo.com\",\"telefono\":\"88887777\"}"))
            .andExpect(status().isBadRequest());
        verify(claves, never()).enviarCodigo(anyString());
    }

    @Test
    void feliz200AunqueFalleElCorreo() throws Exception {
        when(tiendas.aceptar(any(), anyBoolean(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Map.of("correo", "ana@correo.com", "siguiente", "DEFINIR_CLAVE"));
        doThrow(new RuntimeException("smtp caido")).when(claves).enviarCodigo(anyString());

        mvc.perform(post("/api/public/tienda-rapida/token-abc")
                .contentType(MediaType.APPLICATION_JSON)
                .content(CUERPO_FELIZ))
            .andExpect(status().isOk());

        verify(tiendas).aceptar(eq("token-abc"), eq(true), any(), any(),
            eq("Ana Perez"), eq("1-1234-0567"), eq("ana@correo.com"), eq("88887777"));
        verify(claves).enviarCodigo("ana@correo.com");
    }
}
