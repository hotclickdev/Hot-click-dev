package com.hotclick.controller.pedido;

import com.hotclick.exception.PedidoNoDespachableException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Pedido;
import com.hotclick.service.pedido.PedidoEntregaNegocioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** R-002: mapeo HTTP de POST /api/pedidos/{id}/marcar-entregado (200, 403, 404, 409). */
@DisplayName("PedidoEntregaNegocioController: códigos de respuesta")
class PedidoEntregaNegocioControllerTest {

    private PedidoEntregaNegocioService servicio;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        servicio = mock(PedidoEntregaNegocioService.class);
        mvc = MockMvcBuilders.standaloneSetup(new PedidoEntregaNegocioController(servicio))
            .setControllerAdvice(new com.hotclick.config.GlobalExceptionHandler()).build();
    }

    @Test
    void permitido200() throws Exception {
        when(servicio.marcarEntregado(5L)).thenReturn(new Pedido());
        mvc.perform(post("/api/pedidos/5/marcar-entregado")).andExpect(status().isOk());
    }

    @Test
    void prohibidoPorRolOEmpresa403() throws Exception {
        when(servicio.marcarEntregado(5L)).thenThrow(new TenantAccessDeniedException("no"));
        mvc.perform(post("/api/pedidos/5/marcar-entregado")).andExpect(status().isForbidden());
    }

    @Test
    void prohibidoPorMetodoDeEnvio409() throws Exception {
        when(servicio.marcarEntregado(5L)).thenThrow(new PedidoNoDespachableException("guía"));
        mvc.perform(post("/api/pedidos/5/marcar-entregado")).andExpect(status().isConflict());
    }

    @Test
    void inexistente404() throws Exception {
        when(servicio.marcarEntregado(5L)).thenThrow(new RecursoNoEncontradoException("Pedido no encontrado"));
        mvc.perform(post("/api/pedidos/5/marcar-entregado")).andExpect(status().isNotFound());
    }
}
