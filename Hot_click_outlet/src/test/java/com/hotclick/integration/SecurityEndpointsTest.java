package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests de seguridad: endpoints públicos, autenticados y admin-only.
 * Verifica el modelo de autorización completo sin usar mocks de servicios.
 */
@DisplayName("Security — endpoint authorization tests")
class SecurityEndpointsTest extends BaseIntegrationTest {

    // ── Endpoints públicos — sin auth requerida ───────────────────────────────

    @Test
    @DisplayName("GET /api/health → público, sin token")
    void healthCheck_public_noAuth() throws Exception {
        mockMvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.whatsappModo").doesNotExist());
    }

    @Test
    @DisplayName("GET /api/health/db → público y responde con la base de pruebas arriba")
    void healthBaseDeDatos_public_noAuth() throws Exception {
        mockMvc.perform(get("/api/health/db"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.db").value("UP"));
        // Muchos monitores externos preguntan con HEAD.
        mockMvc.perform(head("/api/health/db")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("QA5-PC-01: GET /api/marketplace/buscar → público, sin token (y page/size fuera de rango no rompen)")
    void marketplaceBuscar_public_noAuth() throws Exception {
        // La consulta nativa usa funciones de Postgres que H2 no tiene: acá solo importa que no pida sesión.
        mockMvc.perform(get("/api/marketplace/buscar").param("q", "cafe"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isNotIn(401, 403));
        mockMvc.perform(get("/api/marketplace/buscar").param("page", "-1").param("size", "0"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isNotIn(401, 403, 500));
    }

    @Test
    @DisplayName("QA5-PC-01: GET /api/marketplace/productos/{id} sin token no da 401; el POST admin sigue protegido")
    void marketplaceDetalle_public_noAuth_adminProtegido() throws Exception {
        mockMvc.perform(get("/api/marketplace/productos/999999"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isNotIn(401, 403));
        mockMvc.perform(post("/api/admin/marketplace/catalogo").contentType("application/json").content("{}"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isIn(401, 403));
    }

    @Test
    @DisplayName("GET /api/productos → público, sin token")
    void productos_public_noAuth() throws Exception {
        mockMvc.perform(get("/api/productos"))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/marcas/publicas → público, sin token")
    void marcasPublicas_public_noAuth() throws Exception {
        mockMvc.perform(get("/api/marcas/publicas"))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/categorias → público, sin token")
    void categorias_public_noAuth() throws Exception {
        mockMvc.perform(get("/api/categorias"))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/auth/login → público, sin token")
    void authLogin_public_noAuth() throws Exception {
        // Solo verificamos que no retorna 401/403 por auth
        // (contraseña >= 6 chars para pasar la validación @Size y llegar al chequeo de credenciales)
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"correo\":\"x@x.com\",\"contrasena\":\"wrongpassword\"}"))
            .andExpect(status().isUnauthorized()); // 401 por credenciales, no por auth filter
    }

    @Test
    @DisplayName("POS: /intent y /stripe ya no existen; /sinpe-onvo (SINPE por ONVO) exige cuerpo y token válido")
    void posQrOnvo_eliminado() throws Exception {
        for (String ruta : new String[]{"intent"}) {
            mockMvc.perform(post("/api/pos/qr/pago/tokeninexistente99/" + ruta))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                    .isIn(404, 405));
        }
        // /stripe ya no es permitAll (regla huérfana retirada): sin sesión no entra, ya no hay ruta pública.
        mockMvc.perform(post("/api/pos/qr/pago/tokeninexistente99/stripe"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isIn(401, 403, 404, 405));
        // SINPE del POS volvió a ONVO a propósito: sin cuerpo nunca cobra ni crea intent.
        mockMvc.perform(post("/api/pos/qr/pago/tokeninexistente99/sinpe-onvo"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isIn(400, 404));
    }

    @Test
    @DisplayName("POS: /tarjeta-onvo es público pero con token inexistente da 404 (ni 401 ni 500) y no crea checkout")
    void posQrTarjetaOnvo_tokenInexistente404() throws Exception {
        mockMvc.perform(post("/api/pos/qr/pago/tokeninexistente99/tarjeta-onvo"))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POS: /recibo es público y con el interruptor apagado (por defecto) responde 404")
    void posQrRecibo_apagado404() throws Exception {
        mockMvc.perform(post("/api/pos/qr/pago/tokeninexistente99/recibo")
                .contentType(MediaType.APPLICATION_JSON).content("{\"correo\":\"compra@cliente.example\"}"))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Ocasiones: lectura pública sin token, slug inexistente 404 y fijar ocasiones exige sesión")
    void ocasiones_publicas_y_escritura_protegida() throws Exception {
        mockMvc.perform(get("/api/public/ocasiones")).andExpect(status().isOk());
        mockMvc.perform(get("/api/public/ocasiones/no-existe-zz/productos")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/ocasiones/no-existe-zz/negocios")).andExpect(status().isNotFound());
        // Sin sesión: no entra a la edición de ocasiones.
        mockMvc.perform(put("/api/admin/productos/1/ocasiones").contentType(MediaType.APPLICATION_JSON)
                .content("{\"slugs\":[\"regalar\"]}"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isIn(401, 403));
    }

    @Test
    @DisplayName("Ocasiones: un negocio (EMPRENDEDOR) o comprador NO puede editarlas (403); el ADMIN sí lista")
    void ocasiones_edicionSoloAdmin() throws Exception {
        var rol = obtenerOCrearRol(com.hotclick.utils.Constants.ROL_EMPRENDEDOR, 5);
        var negocio = crearUsuario("negocio-ocasiones@hotclick.cr", "Negocio", rol);
        String tokenNegocio = tokenPara(negocio, com.hotclick.utils.Constants.ROL_EMPRENDEDOR);
        String cuerpo = "{\"slugs\":[\"regalar\"]}";
        String cuerpoOcasion = "{\"slug\":\"nueva\",\"nombreEs\":\"a\",\"nombreEn\":\"b\",\"nombrePt\":\"c\"}";
        for (String token : new String[] {tokenNegocio, userToken}) {
            mockMvc.perform(put("/api/admin/productos/1/ocasiones").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/productos/1/ocasiones").header("Authorization", token))
                .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/admin/ocasiones").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpoOcasion)).andExpect(status().isForbidden());
            mockMvc.perform(put("/api/admin/ocasiones/1").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpoOcasion)).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/ocasiones").header("Authorization", token))
                .andExpect(status().isForbidden());
        }
        // La ruta vieja del negocio ya no existe como escritura de ocasiones.
        mockMvc.perform(put("/api/productos/1/ocasiones").header("Authorization", tokenNegocio)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                .isNotEqualTo(200));
        mockMvc.perform(get("/api/admin/ocasiones").header("Authorization", adminToken)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Ocasiones: nombres con <, > o control e ícono fuera de [a-z0-9-] dan 400 al ADMIN")
    void ocasiones_textosPeligrososDan400() throws Exception {
        String[] malos = {
            "{\"slug\":\"x-ok\",\"nombreEs\":\"<b>a</b>\",\"nombreEn\":\"b\",\"nombrePt\":\"c\"}",
            "{\"slug\":\"x-ok\",\"nombreEs\":\"a\",\"nombreEn\":\"b>\",\"nombrePt\":\"c\"}",
            "{\"slug\":\"x-ok\",\"nombreEs\":\"a\",\"nombreEn\":\"b\",\"nombrePt\":\"c\\u0007\"}",
            "{\"slug\":\"x-ok\",\"nombreEs\":\"a\",\"nombreEn\":\"b\",\"nombrePt\":\"c\",\"icono\":\"Gift\"}",
            "{\"slug\":\"x-ok\",\"nombreEs\":\"a\",\"nombreEn\":\"b\",\"nombrePt\":\"c\",\"icono\":\"a<b\"}",
        };
        for (String cuerpo : malos) {
            mockMvc.perform(post("/api/admin/ocasiones").header("Authorization", adminToken)
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isBadRequest());
            mockMvc.perform(put("/api/admin/ocasiones/1").header("Authorization", adminToken)
                    .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isBadRequest());
        }
    }

    // ── Endpoints autenticados — requieren JWT válido ─────────────────────────

    @Test
    @DisplayName("GET /api/pedidos/usuario/{id} sin token → 401")
    void pedidosUsuario_noToken_returns401() throws Exception {
        mockMvc.perform(get("/api/pedidos/usuario/1"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/pedidos/usuario/{id} con token válido → 200")
    void pedidosUsuario_withToken_returns200() throws Exception {
        mockMvc.perform(get("/api/pedidos/usuario/" + testUser.getId())
                .header("Authorization", userToken))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/payments/checkout sin token → 401")
    void checkoutSinToken_returns401() throws Exception {
        mockMvc.perform(post("/api/payments/checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    // ── Endpoints admin-only (ADMIN_IT) ───────────────────────────────────────

    @Test
    @DisplayName("GET /api/pedidos (list all) sin token → 401")
    void listarPedidos_noToken_returns401() throws Exception {
        mockMvc.perform(get("/api/pedidos"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/pedidos (list all) con token user → 403")
    void listarPedidos_userToken_returns403() throws Exception {
        mockMvc.perform(get("/api/pedidos")
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/pedidos (list all) con token admin → 200")
    void listarPedidos_adminToken_returns200() throws Exception {
        mockMvc.perform(get("/api/pedidos")
                .header("Authorization", adminToken))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/pedidos/manual con token user → 403")
    void crearPedidoManual_userToken_returns403() throws Exception {
        mockMvc.perform(post("/api/pedidos/manual")
                .header("Authorization", userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/pedidos/pendientes con token user → 403")
    void pedidosPendientes_userToken_returns403() throws Exception {
        mockMvc.perform(get("/api/pedidos/pendientes")
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/pedidos/pendientes con token admin → 200")
    void pedidosPendientes_adminToken_returns200() throws Exception {
        mockMvc.perform(get("/api/pedidos/pendientes")
                .header("Authorization", adminToken))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/admin/** con token user → 403")
    void adminDashboard_userToken_returns403() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/kpis")
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/inventario/paquetes sin token → 401")
    void inventarioPaquetes_noToken_returns401() throws Exception {
        mockMvc.perform(get("/api/inventario/paquetes"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/inventario/paquetes con token user → 403")
    void inventarioPaquetes_userToken_returns403() throws Exception {
        mockMvc.perform(get("/api/inventario/paquetes")
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/inventario/paquetes con token admin → 200")
    void inventarioPaquetes_adminToken_returns200() throws Exception {
        mockMvc.perform(get("/api/inventario/paquetes")
                .header("Authorization", adminToken))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/inventario/paquetes/{id}/reabrir sin token → 401")
    void inventarioPaquetesReabrir_noToken_returns401() throws Exception {
        mockMvc.perform(post("/api/inventario/paquetes/1/reabrir"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/inventario/paquetes/{id}/reabrir con token user → 403")
    void inventarioPaquetesReabrir_userToken_returns403() throws Exception {
        mockMvc.perform(post("/api/inventario/paquetes/1/reabrir")
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    // ── Cross-user access ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Usuario no puede ver pedidos de otro usuario")
    void user_cannotSeeOtherUserPedidos() throws Exception {
        // testUser intenta acceder a pedidos de adminUser
        mockMvc.perform(get("/api/pedidos/usuario/" + adminUser.getId())
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    // ── Webhooks — públicos (sin auth) ────────────────────────────────────────

    @Test
    @DisplayName("DELETE /api/public/shopping-assistant/session/{id} sin token → no 401")
    void shoppingAssistantExpire_public_noAuth() throws Exception {
        mockMvc.perform(delete("/api/public/shopping-assistant/session/00000000-0000-4000-8000-000000000000"))
            .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("POST /api/webhooks/payxpert → 410 Gone (PayXpert archivado 2026-05-21)")
    void webhookPayxpert_public_noAuthRequired() throws Exception {
        mockMvc.perform(post("/api/webhooks/payxpert")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"OrderID\":\"TEST\",\"ErrorCode\":\"000\",\"Status\":\"Authorised\"}"))
            .andExpect(status().isGone());
    }

    // ── Inputs malformados ────────────────────────────────────────────────────

    @Test
    @DisplayName("JSON malformado → 400 Bad Request")
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ this is : not json }"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Token JWT con firma alterada → 401")
    void tamperedJwt_returns401() throws Exception {
        String validToken = userToken.replace("Bearer ", "");
        // Alterar los últimos 5 caracteres de la firma
        String tampered = "Bearer " + validToken.substring(0, validToken.length() - 5) + "XXXXX";

        mockMvc.perform(get("/api/pedidos/usuario/" + testUser.getId())
                .header("Authorization", tampered))
            .andExpect(status().isUnauthorized());
    }
}
