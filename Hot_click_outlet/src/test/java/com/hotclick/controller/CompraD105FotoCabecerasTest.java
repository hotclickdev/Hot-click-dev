package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.service.d105.CompraD105Service;
import com.hotclick.service.d105.FotoCompra;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La foto de una compra D105 se sirve con cabeceras anti-sniffing y sin caché compartida. */
class CompraD105FotoCabecerasTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        CompraD105Service service = mock(CompraD105Service.class);
        when(service.foto(7L)).thenReturn(new FotoCompra(new byte[]{1, 2, 3}, "image/png"));
        mvc = MockMvcBuilders.standaloneSetup(
                new CompraD105Controller(service, mock(CompanyScope.class))).build();
    }

    @Test
    void fotoConCabecerasDeSeguridad() throws Exception {
        mvc.perform(get("/api/admin/d105/compras/7/foto"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("Content-Security-Policy", "default-src 'none'"))
            .andExpect(header().string("Cache-Control", "private, no-store"))
            .andExpect(content().contentType("image/png"))
            .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }
}
