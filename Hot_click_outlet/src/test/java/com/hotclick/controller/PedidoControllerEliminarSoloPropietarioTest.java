package com.hotclick.controller;

import com.hotclick.controller.pedido.PedidoTenantResponder;
import com.hotclick.model.Pedido;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.PedidoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** QA R-001: DELETE /api/pedidos/{id} solo para el propietario (o ADMIN de plataforma); EDITOR/ADMIN de equipo → 403. */
@DisplayName("PedidoController.eliminarPedido: solo propietario")
class PedidoControllerEliminarSoloPropietarioTest {

    private MockMvc mvc;
    private PedidoService pedidoService;
    private PropietarioGuard guard;

    @BeforeEach
    void setUp() {
        pedidoService = mock(PedidoService.class);
        Pedido p = new Pedido();
        p.setId(5L);
        com.hotclick.model.Empresa e = new com.hotclick.model.Empresa();
        e.setId(7L);
        p.setEmpresa(e);
        when(pedidoService.buscarPorId(5L)).thenReturn(p);
        CompanyScope scope = mock(CompanyScope.class);
        guard = mock(PropietarioGuard.class);

        PedidoTenantResponder responder = new PedidoTenantResponder();
        ReflectionTestUtils.setField(responder, "pedidoService", pedidoService);
        ReflectionTestUtils.setField(responder, "companyScope", scope);

        PedidoController c = new PedidoController();
        ReflectionTestUtils.setField(c, "pedidoService", pedidoService);
        ReflectionTestUtils.setField(c, "pedidoTenantResponder", responder);
        ReflectionTestUtils.setField(c, "propietarioGuard", guard);
        mvc = MockMvcBuilders.standaloneSetup(c)
            .setControllerAdvice(new com.hotclick.config.GlobalExceptionHandler()).build();
    }

    @Test
    @DisplayName("miembro de equipo (EDITOR/ADMIN de equipo) → 403 y no se borra")
    void equipo_403() throws Exception {
        when(guard.puedeGestionarEmpresa(7L)).thenReturn(false);
        mvc.perform(delete("/api/pedidos/5")).andExpect(status().isForbidden());
        verify(pedidoService, never()).eliminarPedido(any());
    }

    @Test
    @DisplayName("propietario → 200 y se borra")
    void propietario_200() throws Exception {
        when(guard.puedeGestionarEmpresa(7L)).thenReturn(true);
        mvc.perform(delete("/api/pedidos/5")).andExpect(status().isOk());
        verify(pedidoService).eliminarPedido(5L);
    }
}
