package com.hotclick.integration;

import com.hotclick.exception.EmpresaRequeridaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regresión H-79: el administrador de plataforma (sin negocio en el token) que creaba una cotización recibía
 * 500 «The given id must not be null» (CotizacionService.crear hacía findById(null)). Debe recibir el mismo
 * 403 con código {@code EMPRESA_REQUERIDA} que el resto de pantallas de negocio (H-38, #767). La ruta pública
 * por enlace no depende del negocio y no cambia.
 */
@DisplayName("[REGRESION H-79] Cotizaciones sin negocio en el token → 403 EMPRESA_REQUERIDA, no 500")
class CotizacionesSinNegocioTest extends BaseIntegrationTest {

    private static final String COTIZACION =
        "{\"clienteId\":1,\"items\":[{\"tipo\":\"TEMPORAL\",\"nombre\":\"X\",\"cantidad\":1,\"precioUnitario\":1000}]}";

    private void esEmpresaRequerida(MockHttpServletRequestBuilder req) throws Exception {
        mockMvc.perform(req.header("Authorization", adminToken))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.data.codigo").value(EmpresaRequeridaException.CODIGO));
    }

    @Test
    @DisplayName("ADMIN de plataforma: crear cotización → 403 EMPRESA_REQUERIDA (antes 500)")
    void adminCrear() throws Exception {
        esEmpresaRequerida(post("/api/cotizaciones").contentType(MediaType.APPLICATION_JSON).content(COTIZACION));
    }

    @Test
    @DisplayName("ADMIN de plataforma: listar y KPIs de cotizaciones → 403 EMPRESA_REQUERIDA")
    void adminListarYKpis() throws Exception {
        esEmpresaRequerida(get("/api/cotizaciones"));
        esEmpresaRequerida(get("/api/cotizaciones/kpis"));
    }

    @Test
    @DisplayName("ADMIN de plataforma: detalle, editar, estado, duplicar y eliminar → 403 EMPRESA_REQUERIDA")
    void adminPorId() throws Exception {
        esEmpresaRequerida(get("/api/cotizaciones/1"));
        esEmpresaRequerida(put("/api/cotizaciones/1").contentType(MediaType.APPLICATION_JSON).content(COTIZACION));
        esEmpresaRequerida(put("/api/cotizaciones/1/estado").param("estado", "ENVIADA"));
        esEmpresaRequerida(post("/api/cotizaciones/1/duplicar"));
        esEmpresaRequerida(delete("/api/cotizaciones/1"));
    }
}
