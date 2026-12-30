package com.hotclick.controller;

import com.hotclick.controller.pedido.PedidoAccessGuard;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaService;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaVista;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Autorización de los tres controladores de la factura por pedido (comprador, negocio y plataforma). */
@DisplayName("Factura por pedido: autorización de los controladores")
class FacturaPedidoControllersAutorizacionTest {

    private final ObligacionFacturaService servicio = mock(ObligacionFacturaService.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private final HttpServletRequest req = mock(HttpServletRequest.class);

    @Test
    @DisplayName("Comprador: una sesión de negocio o de soporte (impersonación) recibe 403 y no toca el servicio")
    void compradorSoloComprador() {
        PedidoAccessGuard guard = mock(PedidoAccessGuard.class);
        when(guard.extractUserId(req)).thenReturn(5L);
        var c = new CompradorFacturaPedidoController(guard, scope, servicio, mock(RateLimiter.class));
        when(scope.getCurrentEmpresaId()).thenReturn(7L);
        assertThat(c.estado(9L, req).getStatusCode().value()).isEqualTo(403);
        assertThat(c.pedir(9L, new CompradorFacturaPedidoController.SolicitudFactura("123456789", "Ana", "a@b.com"), req).getStatusCode().value()).isEqualTo(403);
        when(scope.getCurrentEmpresaId()).thenReturn(null);
        when(scope.isImpersonating()).thenReturn(true);
        assertThat(c.estado(9L, req).getStatusCode().value()).isEqualTo(403);
        verify(servicio, never()).elegibilidad(anyLong(), anyLong());
        verify(servicio, never()).solicitar(anyLong(), anyLong(), any(), any(), any());
    }

    @Test
    @DisplayName("Negocio: LECTOR, CAJERO o soporte no suben el XML (403); el equipo no recibe los datos del comprador")
    void negocioSoloPropietarioSubeYVeDatos() {
        PropietarioGuard propietario = mock(PropietarioGuard.class);
        ObligacionFacturaVista vista = mock(ObligacionFacturaVista.class);
        var c = new EmpresaFacturaPedidoController(scope, propietario, vista, servicio);
        when(scope.requireEmpresaId()).thenReturn(7L);
        var xml = new MockMultipartFile("xml", "f.xml", "text/xml", "<x/>".getBytes());

        when(propietario.puedeGestionarEmpresa(7L)).thenReturn(false); // LECTOR / CAJERO / EMPLEADO
        assertThat(c.subirXml(3L, xml).getStatusCode().value()).isEqualTo(403);
        c.resumen();
        verify(vista).delNegocio(7L, false, false);

        when(propietario.puedeGestionarEmpresa(7L)).thenReturn(true);
        when(propietario.puedeLeerDatosDueno(7L)).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(true); // soporte
        assertThat(c.subirXml(3L, xml).getStatusCode().value()).isEqualTo(403);
        c.resumen();
        verify(vista).delNegocio(7L, false, true); // soporte: ve el dinero, no los datos del comprador
        verify(servicio, never()).subirXml(anyLong(), anyLong(), any());

        when(scope.isImpersonating()).thenReturn(false);
        c.resumen();
        verify(vista).delNegocio(7L, true, true);
    }

    @Test
    @DisplayName("Plataforma: todo /api/admin/factura-obligaciones exige ADMIN y no hay métodos sin proteger")
    void adminSoloAdmin() {
        Class<?> k = AdminFacturaObligacionController.class;
        PreAuthorize pa = k.getAnnotation(PreAuthorize.class);
        assertThat(pa).isNotNull();
        assertThat(pa.value()).isEqualTo("hasRole('ADMIN')");
        assertThat(k.getAnnotation(RequestMapping.class).value()).containsExactly("/api/admin/factura-obligaciones");
        for (Method m : k.getDeclaredMethods()) {
            PreAuthorize propio = m.getAnnotation(PreAuthorize.class);
            // Un método no puede aflojar el requisito del controlador.
            if (propio != null) assertThat(propio.value()).contains("ADMIN");
        }
        assertThat(Arrays.stream(k.getDeclaredMethods()).filter(m -> m.getName().equals("anular") || m.getName().equals("levantar")).count()).isEqualTo(2);
    }
}
