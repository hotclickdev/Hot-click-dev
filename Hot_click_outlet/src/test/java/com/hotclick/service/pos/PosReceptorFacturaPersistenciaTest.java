package com.hotclick.service.pos;

import com.hotclick.dto.PosVentaDTO;
import com.hotclick.dto.ReceptorFacturaDTO;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PosQrSesion;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("El receptor de la factura llega al pedido (venta directa y cobro por QR)")
class PosReceptorFacturaPersistenciaTest {

    private static ReceptorFacturaDTO dto(String tipo, String id) {
        ReceptorFacturaDTO r = new ReceptorFacturaDTO();
        r.setTipoIdentificacion(tipo);
        r.setIdentificacion(id);
        r.setNombre("Cliente de Prueba");
        r.setCorreo("prueba@example.com");
        return r;
    }

    private static Pedido ventaDirecta(PosVentaDTO v) {
        Empresa e = new Empresa();
        e.setId(1L);
        return ReflectionTestUtils.invokeMethod(new PosVentaService(), "armarPedido", v, new Usuario(), new Bodega(), e);
    }

    private static PosVentaDTO venta(boolean factura, ReceptorFacturaDTO r) {
        PosVentaDTO v = new PosVentaDTO();
        v.setMetodoPago("EFECTIVO");
        v.setFacturaElectronica(factura);
        v.setReceptorFactura(r);
        return v;
    }

    @Test
    @DisplayName("Venta directa con factura: el receptor validado queda en el pedido")
    void ventaDirectaGuardaReceptor() {
        Pedido p = ventaDirecta(venta(true, dto("nite", "2100-123456")));
        assertThat(p.tieneReceptorFactura()).isTrue();
        assertThat(p.getReceptorFacturaTipo()).isEqualTo("04");
        assertThat(p.getReceptorFacturaIdentificacion()).isEqualTo("2100123456");
        assertThat(p.getReceptorFacturaNombre()).isEqualTo("Cliente de Prueba");
        assertThat(p.getReceptorFacturaCorreo()).isEqualTo("prueba@example.com");
    }

    @Test
    @DisplayName("Sin factura electrónica no se guarda el receptor aunque venga en el cuerpo")
    void sinFacturaNoSeGuarda() {
        assertThat(ventaDirecta(venta(false, dto("fisica", "111111111"))).tieneReceptorFactura()).isFalse();
    }

    @Test
    @DisplayName("Con factura y sin receptor el pedido queda como antes")
    void sinReceptorComoAntes() {
        assertThat(ventaDirecta(venta(true, null)).tieneReceptorFactura()).isFalse();
    }

    @Test
    @DisplayName("Receptor inválido rechaza la venta con mensaje fijo")
    void receptorInvalidoRechaza() {
        assertThatThrownBy(() -> ventaDirecta(venta(true, dto("fisica", "123"))))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(ReceptorFactura.MSG_IDENTIFICACION);
    }

    @Test
    @DisplayName("Cobro QR: el receptor de la sesión pasa al pedido; sin receptor no pasa nada")
    void qrCopiaReceptorAlPedido() {
        PosQrSesion s = new PosQrSesion();
        s.setFacturaElectronica(true);
        s.setReceptorFactura("02", "3101123456", "Empresa de Prueba SA", "empresa@example.test");
        Pedido p = ReflectionTestUtils.invokeMethod(new PosQrPedidoFactory(), "armarPedido", s, "SINPE",
            new Empresa(), new Usuario(), new Bodega(), new Usuario());
        assertThat(p.getReceptorFacturaTipo()).isEqualTo("02");
        assertThat(p.getReceptorFacturaIdentificacion()).isEqualTo("3101123456");

        PosQrSesion sin = new PosQrSesion();
        sin.setFacturaElectronica(true);
        Pedido q = ReflectionTestUtils.invokeMethod(new PosQrPedidoFactory(), "armarPedido", sin, "SINPE",
            new Empresa(), new Usuario(), new Bodega(), new Usuario());
        assertThat(q.tieneReceptorFactura()).isFalse();
    }
}
