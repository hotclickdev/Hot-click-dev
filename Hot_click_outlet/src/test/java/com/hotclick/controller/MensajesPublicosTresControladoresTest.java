package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.exception.StockInsuficienteException;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.EncargoService;
import com.hotclick.service.VentaService;
import com.hotclick.service.d105.CompraD105Service;
import com.hotclick.utils.ErrorPublico;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Los tres controladores que aún usaban e.getMessage() responden como el resto del sistema:
 * mensajes propios llegan intactos y errores de librería salen como ErrorPublico.GENERICO.
 */
class MensajesPublicosTresControladoresTest {

    private static RuntimeException errorDeLibreria() {
        // NFE del JDK: primer frame ajeno a com.hotclick → siempre genérico.
        RuntimeException nfe = null;
        try { Long.parseLong("tabla_usuarios_clientes"); } catch (NumberFormatException e) { nfe = e; }
        return nfe;
    }

    // ── VentaController ─────────────────────────────────────────────────────

    private VentaController venta(RespuestaExcepcion alCrear) {
        VentaController c = new VentaController();
        VentaService ventas = mock(VentaService.class);
        UserDetails operador = mock(UserDetails.class);
        when(operador.getUsername()).thenReturn("vendedor@tienda.cr");
        when(ventas.crearVenta(any(), anyString(), any()))
            .thenAnswer(inv -> { throw alCrear.excepcion(); });
        ReflectionTestUtils.setField(c, "ventaService", ventas);
        ReflectionTestUtils.setField(c, "pedidoService", mock(com.hotclick.service.PedidoService.class));
        ReflectionTestUtils.setField(c, "usuarioRepository", mock(UsuarioRepository.class));
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.requireEmpresaId()).thenReturn(7L);
        ReflectionTestUtils.setField(c, "companyScope", scope);
        operadorDePrueba = operador;
        return c;
    }

    private UserDetails operadorDePrueba;

    @Test
    void venta_mensajePropioDeStockLlegaIgual() {
        ResponseDTO r = venta(() -> new StockInsuficienteException("Café molido", 0, 3))
            .crearVenta(new VentaRequestDTO(), operadorDePrueba).getBody();
        assertThat(r.isSuccess()).isFalse();
        assertThat(r.getMessage())
            .isEqualTo("Stock insuficiente para 'Café molido': no hay unidades suficientes para tu pedido");
    }

    @Test
    void venta_validacionPropiaLlegaIgual() {
        ResponseDTO r = venta(() -> new IllegalArgumentException("El cliente no existe"))
            .crearVenta(new VentaRequestDTO(), operadorDePrueba).getBody();
        assertThat(r.getMessage()).isEqualTo("El cliente no existe");
    }

    @Test
    void venta_errorDeLibreriaLlegaGenerico() {
        ResponseDTO r = venta(MensajesPublicosTresControladoresTest::errorDeLibreria)
            .crearVenta(new VentaRequestDTO(), operadorDePrueba).getBody();
        assertThat(r.getMessage()).isEqualTo(ErrorPublico.GENERICO);
    }

    private interface RespuestaExcepcion { RuntimeException excepcion(); }

    // ── CompraD105Controller ────────────────────────────────────────────────

    private CompraD105Controller d105(RespuestaExcepcion alCargar, RespuestaExcepcion alReporte)
            throws java.io.IOException {
        CompraD105Service svc = mock(CompraD105Service.class);
        when(svc.cargar(any(), isNull(), any())).thenAnswer(inv -> { throw alCargar.excepcion(); });
        when(svc.reporte(anyInt(), anyString())).thenAnswer(inv -> { throw alReporte.excepcion(); });
        return new CompraD105Controller(svc, mock(CompanyScope.class));
    }

    @Test
    void d105_mensajePropioDeComprobanteRepetidoLlegaIgual() throws java.io.IOException {
        MockMultipartFile xml = new MockMultipartFile("archivo", "comprobante.xml",
            "application/xml", "<c/>".getBytes());
        ResponseDTO r = d105(() -> new IllegalArgumentException("Este comprobante ya fue cargado"),
                () -> null).cargar(xml, null).getBody();
        assertThat(r.getMessage()).isEqualTo("Este comprobante ya fue cargado");
    }

    @Test
    void d105_errorDeLibreriaAlCargarLlegaGenerico() throws java.io.IOException {
        MockMultipartFile xml = new MockMultipartFile("archivo", "comprobante.xml",
            "application/xml", "<c/>".getBytes());
        ResponseDTO r = d105(MensajesPublicosTresControladoresTest::errorDeLibreria, () -> null).cargar(xml, null).getBody();
        assertThat(r.getMessage()).isEqualTo(ErrorPublico.GENERICO);
    }

    @Test
    void d105_reporte_errorDeLibreriaLlegaGenerico() throws java.io.IOException {
        ResponseDTO r = d105(() -> null, MensajesPublicosTresControladoresTest::errorDeLibreria).reporte(2026, "I").getBody();
        assertThat(r.getMessage()).isEqualTo(ErrorPublico.GENERICO);
    }

    // ── EncargoAdminController ──────────────────────────────────────────────

    private EncargoAdminController encargos(RespuestaExcepcion alAprobar,
                                            RespuestaExcepcion alRechazar,
                                            RespuestaExcepcion alFulfillment) {
        EncargoService svc = mock(EncargoService.class);
        when(svc.aprobar(any(), any())).thenAnswer(inv -> { throw alAprobar.excepcion(); });
        when(svc.rechazar(any(), any())).thenAnswer(inv -> { throw alRechazar.excepcion(); });
        when(svc.actualizarFulfillment(any(), any())).thenAnswer(inv -> { throw alFulfillment.excepcion(); });
        EncargoAdminController c = new EncargoAdminController();
        ReflectionTestUtils.setField(c, "encargoService", svc);
        return c;
    }

    @Test
    void encargo_mensajePropioDeEstadoLlegaIgual() {
        ResponseDTO r = encargos(() -> new IllegalStateException("Solo se pueden aprobar encargos pendientes"),
                () -> null, () -> null).aprobar(1L, null).getBody();
        assertThat(r.getMessage()).isEqualTo("Solo se pueden aprobar encargos pendientes");
    }

    @Test
    void encargo_errorDeLibreriaAlRechazarLlegaGenerico() {
        ResponseDTO r = encargos(() -> null, MensajesPublicosTresControladoresTest::errorDeLibreria, () -> null)
            .rechazar(1L, null).getBody();
        assertThat(r.getMessage()).isEqualTo(ErrorPublico.GENERICO);
    }

    @Test
    void encargo_fulfillment_validacionPropiaLlegaIgual() {
        ResponseDTO r = encargos(() -> null, () -> null,
                () -> new IllegalArgumentException("El encargo no acepta fulfillment"))
            .fulfillment(1L, null).getBody();
        assertThat(r.getMessage()).isEqualTo("El encargo no acepta fulfillment");
    }
}
