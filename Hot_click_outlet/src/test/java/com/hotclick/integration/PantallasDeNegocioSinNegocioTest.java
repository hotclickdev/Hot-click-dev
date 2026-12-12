package com.hotclick.integration;

import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regresión H-38 / B-06: el administrador de plataforma (y cualquier cuenta sin negocio) que abre pantallas que son de
 * un negocio recibía 500 («No hay empresa en el token», «The given id must not be null»). Debe recibir el mismo
 * 403 con código {@code EMPRESA_REQUERIDA} que ya dan el resto de rutas de negocio.
 */
@DisplayName("[REGRESION H-38] Pantallas de negocio sin negocio en el token → 403 EMPRESA_REQUERIDA, no 500")
class PantallasDeNegocioSinNegocioTest extends BaseIntegrationTest {

    private String tokenEmprendedorSinNegocio;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Usuario sinNegocio = crearUsuario("sin-negocio-pantallas@test.cr", "Sin Negocio", rolEmp);
        tokenEmprendedorSinNegocio = tokenPara(sinNegocio, Constants.ROL_EMPRENDEDOR);
    }

    private void esEmpresaRequerida(MockHttpServletRequestBuilder req, String token) throws Exception {
        mockMvc.perform(req.header("Authorization", token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.data.codigo").value(EmpresaRequeridaException.CODIGO));
    }

    @Test
    @DisplayName("ADMIN de plataforma: historial de ventas del POS → 403 EMPRESA_REQUERIDA")
    void adminPosHistorial() throws Exception {
        esEmpresaRequerida(get("/api/pos/historial"), adminToken);
    }

    @Test
    @DisplayName("ADMIN de plataforma: historial de cajas → 403 EMPRESA_REQUERIDA")
    void adminCajaHistorial() throws Exception {
        esEmpresaRequerida(get("/api/pos/caja/historial"), adminToken);
    }

    @Test
    @DisplayName("ADMIN de plataforma: abrir caja → 403 EMPRESA_REQUERIDA")
    void adminAbrirCaja() throws Exception {
        esEmpresaRequerida(post("/api/pos/caja/abrir").contentType(MediaType.APPLICATION_JSON)
            .content("{\"montoInicial\":0}"), adminToken);
    }

    @Test
    @DisplayName("ADMIN de plataforma: branding del negocio (GET y PUT) → 403 EMPRESA_REQUERIDA")
    void adminBranding() throws Exception {
        esEmpresaRequerida(get("/api/admin/branding"), adminToken);
        esEmpresaRequerida(put("/api/admin/branding").contentType(MediaType.APPLICATION_JSON)
            .content("{\"tagline\":\"x\"}"), adminToken);
    }

    @Test
    @DisplayName("ADMIN de plataforma: dashboard ejecutivo y guardar resumen → 403 EMPRESA_REQUERIDA")
    void adminExecutive() throws Exception {
        esEmpresaRequerida(get("/api/admin/executive/dashboard"), adminToken);
        esEmpresaRequerida(post("/api/admin/executive/guardar-resumen").contentType(MediaType.APPLICATION_JSON)
            .content("{\"resumen\":\"x\"}"), adminToken);
    }

    @Test
    @DisplayName("Emprendedor sin negocio (registro a medias): historiales del POS → 403 EMPRESA_REQUERIDA")
    void emprendedorSinNegocioHistoriales() throws Exception {
        esEmpresaRequerida(get("/api/pos/historial"), tokenEmprendedorSinNegocio);
        esEmpresaRequerida(get("/api/pos/caja/historial"), tokenEmprendedorSinNegocio);
    }

    @Test
    @DisplayName("Emprendedor sin negocio: vender o cotizar en caja → 403 (antes 400 con texto técnico)")
    void emprendedorSinNegocioVenta() throws Exception {
        String carrito = "{\"metodoPago\":\"EFECTIVO\",\"items\":[{\"productoId\":1,\"cantidad\":1}]}";
        for (String ruta : new String[] {"/api/pos/venta", "/api/pos/venta/cotizar"}) {
            mockMvc.perform(post(ruta).header("Authorization", tokenEmprendedorSinNegocio)
                    .contentType(MediaType.APPLICATION_JSON).content(carrito))
                .andExpect(status().isForbidden());
        }
    }
}
