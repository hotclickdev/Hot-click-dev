package com.hotclick.controller;

import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.WebhookEventRepository;
import com.hotclick.security.CompanyScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S-102 (simulación, día 2): en la vista global del admin, GET /api/admin/pagos/kpis contaba el total con
 * count() (incluye cobros es_prueba) y los capturados sin ellos. Con 3 pagos de prueba daba total 3,
 * capturados 0 y tasaExito 0. El total debe usar la misma base que los capturados.
 */
class AdminPagoKpisControllerTest {

    private final PagoRepository pagos = mock(PagoRepository.class);
    private final WebhookEventRepository webhooks = mock(WebhookEventRepository.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        AdminPagoController c = new AdminPagoController();
        ReflectionTestUtils.setField(c, "pagoRepository", pagos);
        ReflectionTestUtils.setField(c, "webhookEventRepository", webhooks);
        ReflectionTestUtils.setField(c, "companyScope", scope);
        mvc = MockMvcBuilders.standaloneSetup(c).build();
        when(pagos.countByProveedorAndEmpresa(anyString(), any())).thenReturn(0L);
    }

    @Test
    void vistaGlobal_totalExcluyeCobrosDePrueba_comoCapturados() throws Exception {
        when(scope.isPlatformStaff()).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(false);
        // 3 pagos en la tabla, los 3 de pedidos es_prueba: las consultas filtradas devuelven 0.
        when(pagos.count()).thenReturn(3L);
        when(pagos.countByEstadoPagoAndEmpresa(anyString(), isNull())).thenReturn(0L);

        mvc.perform(get("/api/admin/pagos/kpis"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.total").value(0))
            .andExpect(jsonPath("$.data.capturados").value(0))
            .andExpect(jsonPath("$.data.tasaExito").value(0.0));
        verify(pagos, never()).count();
    }

    @Test
    void vistaGlobal_tasaExitoSobreLaMismaBase() throws Exception {
        when(scope.isPlatformStaff()).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(false);
        when(pagos.count()).thenReturn(10L); // 6 reales + 4 de prueba
        when(pagos.countByEstadoPagoAndEmpresa(eq("CAPTURADO"), isNull())).thenReturn(3L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("PENDIENTE"), isNull())).thenReturn(1L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("FALLIDO"), isNull())).thenReturn(1L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("CANCELADO"), isNull())).thenReturn(1L);

        mvc.perform(get("/api/admin/pagos/kpis"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(6))
            .andExpect(jsonPath("$.data.capturados").value(3))
            .andExpect(jsonPath("$.data.tasaExito").value(50.0));
    }

    @Test
    void vistaDeEmpresa_sinCambios() throws Exception {
        when(scope.isPlatformStaff()).thenReturn(false);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("CAPTURADO"), eq(7L))).thenReturn(4L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("PENDIENTE"), eq(7L))).thenReturn(0L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("FALLIDO"), eq(7L))).thenReturn(1L);
        when(pagos.countByEstadoPagoAndEmpresa(eq("CANCELADO"), eq(7L))).thenReturn(0L);

        mvc.perform(get("/api/admin/pagos/kpis"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(5))
            .andExpect(jsonPath("$.data.tasaExito").value(80.0))
            .andExpect(jsonPath("$.data.webhooksErr").value(0));
    }
}
