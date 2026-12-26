package com.hotclick.service.facturacion;

import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Receptor de la factura capturado en la caja: manda sobre el del usuario")
class FacturacionReceptorPosTest {

    private static Usuario usuario() {
        Usuario u = new Usuario();
        u.setNombre("Usuario");
        u.setApellidoPaterno("Registrado");
        u.setCorreo("usuario@example.test");
        u.setIdentificacion("112340567");
        return u;
    }

    @Test
    @DisplayName("El receptor del pedido gana al del usuario y respeta el tipo explícito (NITE)")
    void pedidoGanaYTipoExplicito() {
        Pedido p = new Pedido();
        p.setReceptorFactura("04", "2100123456", "Taller de Prueba", "taller@example.test");
        ComprobanteFiscal cf = new ComprobanteFiscal();
        FacturacionEmisionSupport.copiarReceptor(cf, p, usuario());
        assertThat(cf.getReceptorTipo()).isEqualTo("04"); // por largo (10) habría salido «02»
        assertThat(cf.getReceptorCedula()).isEqualTo("2100123456");
        assertThat(cf.getReceptorNombre()).isEqualTo("Taller de Prueba");
        assertThat(cf.getReceptorCorreo()).isEqualTo("taller@example.test");
    }

    @Test
    @DisplayName("DIMEX explícito de 11 dígitos se conserva como 03")
    void dimexExplicito() {
        Pedido p = new Pedido();
        p.setReceptorFactura("03", "15581234567", "Extranjero Residente", "dimex@example.test");
        ComprobanteFiscal cf = new ComprobanteFiscal();
        assertThat(FacturacionEmisionSupport.copiarReceptorDePedido(cf, p)).isTrue();
        assertThat(cf.getReceptorTipo()).isEqualTo("03");
    }

    @Test
    @DisplayName("Cliente CRM con identificación interna: la factura sale con el receptor capturado")
    void identificacionInternaDelClienteNoImporta() {
        Usuario crm = usuario();
        crm.setIdentificacion("CL2abc123456789012");
        Pedido p = new Pedido();
        p.setReceptorFactura("01", "111111111", "Cliente de Prueba", "prueba@example.com");
        ComprobanteFiscal cf = new ComprobanteFiscal();
        FacturacionEmisionSupport.copiarReceptor(cf, p, crm);
        assertThat(cf.getReceptorCedula()).isEqualTo("111111111");
        assertThat(cf.getReceptorTipo()).isEqualTo("01");
    }

    @Test
    @DisplayName("Sin receptor en el pedido el comportamiento no cambia")
    void sinReceptorComoAntes() {
        ComprobanteFiscal cf = new ComprobanteFiscal();
        assertThat(FacturacionEmisionSupport.copiarReceptorDePedido(cf, new Pedido())).isFalse();
        assertThat(FacturacionEmisionSupport.copiarReceptorDePedido(cf, null)).isFalse();
        assertThat(cf.getReceptorCedula()).isNull();

        FacturacionEmisionSupport.copiarReceptor(cf, new Pedido(), usuario());
        assertThat(cf.getReceptorCedula()).isEqualTo("112340567");
        assertThat(cf.getReceptorTipo()).isEqualTo("01");

        ComprobanteFiscal sinNada = new ComprobanteFiscal();
        FacturacionEmisionSupport.copiarReceptor(sinNada, new Pedido(), null);
        assertThat(sinNada.getReceptorCedula()).isNull();
    }
}
