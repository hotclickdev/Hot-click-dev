package com.hotclick.controller;

import com.hotclick.exception.TurnoCajaRequeridoException;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.pos.PosVentaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("POS: vender sin turno abierto responde 400 con código estable")
class PosControllerTurnoRequeridoTest {

    private final PosVentaService ventaService = mock(PosVentaService.class);
    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        PosController controller = new PosController();
        ReflectionTestUtils.setField(controller, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(controller, "posVentaService", ventaService);
        when(jwtUtil.extractUserId("tok")).thenReturn(5L);
        when(jwtUtil.extractEmpresaId("tok")).thenReturn(1L);
        when(jwtUtil.extractUsername("tok")).thenReturn("caja@test.cr");
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("sin turno: 400, mensaje claro y data.codigo = POS_TURNO_REQUERIDO")
    void sinTurno() throws Exception {
        when(ventaService.crearVenta(any(), anyLong(), anyLong(), anyString()))
            .thenThrow(new TurnoCajaRequeridoException(TurnoCajaRequeridoException.MSG_SIN_TURNO));
        mvc.perform(post("/api/pos/venta").header("Authorization", "Bearer tok")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"productoId\":1,\"cantidad\":1}],\"metodoPago\":\"EFECTIVO\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(TurnoCajaRequeridoException.MSG_SIN_TURNO))
            .andExpect(jsonPath("$.data.codigo").value("POS_TURNO_REQUERIDO"));
    }

    @Test
    @DisplayName("otro error de estado sigue sin código (no se confunde con falta de turno)")
    void otroError() throws Exception {
        when(ventaService.crearVenta(any(), anyLong(), anyLong(), anyString()))
            .thenThrow(new IllegalStateException("Producto sin precio"));
        mvc.perform(post("/api/pos/venta").header("Authorization", "Bearer tok")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"productoId\":1,\"cantidad\":1}],\"metodoPago\":\"EFECTIVO\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data").doesNotExist());
    }
}
