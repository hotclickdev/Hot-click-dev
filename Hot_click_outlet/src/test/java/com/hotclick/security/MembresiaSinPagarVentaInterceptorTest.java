package com.hotclick.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.repository.EmpresaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("H-37: aprobado sin pagar la membresía prepara la tienda pero no vende")
class MembresiaSinPagarVentaInterceptorTest {

    private final CompanyScope scope = mock(CompanyScope.class);
    private final EmpresaRepository repo = mock(EmpresaRepository.class);
    private final MembresiaSinPagarVentaInterceptor it =
        new MembresiaSinPagarVentaInterceptor(scope, repo, new ObjectMapper());

    private boolean pasa(String metodo, String ruta, MockHttpServletResponse res) throws Exception {
        return it.preHandle(new MockHttpServletRequest(metodo, ruta), res, new Object());
    }

    private void negocioEnEstado(String estadoPlan) {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(repo.findEstadoPlanById(7L)).thenReturn(Optional.ofNullable(estadoPlan));
    }

    @ParameterizedTest(name = "sin pagar: {0} {1} → 403 MEMBRESIA_INACTIVA")
    @CsvSource({
        "POST,/api/pos/caja/abrir", "POST,/api/pos/venta", "POST,/api/pos/qr", "POST,/api/pos/qr/",
        "POST,/api/pedidos", "POST,/api/pedidos/manual", "POST,/api/ventas"
    })
    void sinPagar_noVende(String metodo, String ruta) throws Exception {
        negocioEnEstado("REQUIERE_MEMBRESIA");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertFalse(pasa(metodo, ruta, res));
        assertEquals(403, res.getStatus());
        String cuerpo = res.getContentAsString();
        assertTrue(cuerpo.contains("MEMBRESIA_INACTIVA"));
        assertTrue(cuerpo.contains("Activa tu membres"));
    }

    @ParameterizedTest(name = "la ruta se compara ya normalizada: {0}")
    @ValueSource(strings = {"/api/%76entas", "/api/ventas;x=1", "/api//ventas", "/api/pos/%76enta"})
    void rutaNormalizada_mismaRegla(String ruta) throws Exception {
        negocioEnEstado("REQUIERE_MEMBRESIA");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertFalse(pasa("POST", ruta, res));
        assertEquals(403, res.getStatus());
    }

    @ParameterizedTest(name = "sin pagar: preparar {0} {1} pasa")
    @CsvSource({
        "POST,/api/productos", "PUT,/api/productos/5", "POST,/api/bodegas", "GET,/api/pedidos",
        "GET,/api/pos/caja/activo", "POST,/api/pos/venta/cotizar", "PUT,/api/pos/caja/3/cerrar",
        "GET,/api/tenant/info", "POST,/api/billing/checkout/2"
    })
    void sinPagar_preparaSi(String metodo, String ruta) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertTrue(pasa(metodo, ruta, res));
        verifyNoInteractions(repo);
    }

    @ParameterizedTest(name = "pagado ({0}): sigue vendiendo")
    @ValueSource(strings = {"ACTIVO", "TRIAL", "PAST_DUE", "VENCIDO"})
    void pagado_sigueVendiendo(String estadoPlan) throws Exception {
        negocioEnEstado(estadoPlan);
        for (String ruta : MembresiaSinPagarVentaInterceptor.rutas()) {
            MockHttpServletResponse res = new MockHttpServletResponse();
            assertTrue(pasa("POST", ruta, res), "debería pasar " + ruta);
            assertEquals(200, res.getStatus());
        }
    }

    @ParameterizedTest(name = "estado_plan nulo (negocio antiguo) sigue vendiendo")
    @NullSource
    void estadoNulo_sigueVendiendo(String estadoPlan) throws Exception {
        negocioEnEstado(estadoPlan);
        assertTrue(pasa("POST", "/api/pos/venta", new MockHttpServletResponse()));
    }

    @Test
    @DisplayName("sin negocio propio (comprador o plataforma) → no aplica")
    void sinNegocio_pasa() throws Exception {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(null);
        assertTrue(pasa("POST", "/api/pedidos", new MockHttpServletResponse()));
        verifyNoInteractions(repo);
    }

    @Test
    @DisplayName("las rutas registradas cubren todas las ventas bloqueadas")
    void rutasRegistradas() {
        assertEquals(6, Arrays.stream(MembresiaSinPagarVentaInterceptor.rutas()).distinct().count());
    }

    @ParameterizedTest(name = "suspendido por recargo de factura: {0} → 403 NEGOCIO_SUSPENDIDO_FACTURA")
    @ValueSource(strings = {"/api/pos/caja/abrir", "/api/pos/venta", "/api/pos/qr", "/api/pedidos/manual", "/api/ventas"})
    void suspendidoPorFactura_noVende(String ruta) throws Exception {
        negocioEnEstado("ACTIVO");
        when(repo.findSuspendidoFacturaById(7L)).thenReturn(Optional.of(true));
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertFalse(pasa("POST", ruta, res));
        assertEquals(403, res.getStatus());
        assertTrue(res.getContentAsString().contains("NEGOCIO_SUSPENDIDO_FACTURA"));
    }

    @Test
    @DisplayName("suspendido por recargo de factura: el panel (preparar, entregar pedidos, pagar) sigue disponible")
    void suspendidoPorFactura_panelSigue() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertTrue(pasa("PUT", "/api/pedidos/5/estado", res));
        assertTrue(pasa("GET", "/api/empresa/factura-pedidos", new MockHttpServletResponse()));
        assertTrue(pasa("POST", "/api/empresa/factura-pedidos/5/xml", new MockHttpServletResponse()));
    }

    @Test
    @DisplayName("sin suspender por factura y con membresía: vende")
    void noSuspendido_vende() throws Exception {
        negocioEnEstado("ACTIVO");
        when(repo.findSuspendidoFacturaById(7L)).thenReturn(Optional.of(false));
        assertTrue(pasa("POST", "/api/pos/venta", new MockHttpServletResponse()));
    }
}
