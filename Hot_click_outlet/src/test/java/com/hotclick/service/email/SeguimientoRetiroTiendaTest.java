package com.hotclick.service.email;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SeguimientoRetiroTienda — el retiro apunta a la tienda del pedido, no siempre a HotClick")
class SeguimientoRetiroTiendaTest {

    private final SeguimientoEstadoEmailBuilder builder = new SeguimientoEstadoEmailBuilder();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(builder, "layout", new EmailLayoutHelper());
    }

    private Pedido pedido(String estado, Long empresaId, String nombre) {
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido("ORD-1048");
        pedido.setEstadoPedido(estado);
        pedido.setMetodoEnvio(Constants.ENVIO_RETIRO);
        if (empresaId != null) {
            Empresa empresa = new Empresa();
            empresa.setId(empresaId);
            empresa.setNombreComercial(nombre);
            pedido.setEmpresa(empresa);
        }
        Usuario cliente = new Usuario();
        cliente.setNombre("Andrea");
        pedido.setUsuarioFinal(cliente);
        return pedido;
    }

    @Test
    @DisplayName("Negocio de la plataforma: conserva el punto HotClick y el enlace de Waze")
    void plataforma() {
        Pedido pedido = pedido("LISTO_RETIRO", Constants.EMPRESA_PLATAFORMA_ID, "HotClick");
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda: HotClick · Centro Comercial")
            .contains("waze.com");
    }

    @Test
    @DisplayName("Otra tienda: retiro con su nombre, sin Centro Comercial ni Waze")
    void otraTienda() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, "Casa Luna 506");
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda: Casa Luna 506. Coordiná el lugar y la hora con la tienda antes de ir.")
            .doesNotContain("Centro Comercial")
            .doesNotContain("waze.com");
    }

    @Test
    @DisplayName("Tienda sin nombre: retiro genérico sin punto ni enlace de mapa")
    void tiendaSinNombre() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, null);
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda. Coordiná el lugar y la hora con la tienda antes de ir.")
            .doesNotContain("Centro Comercial")
            .doesNotContain("waze.com");
    }

    @Test
    @DisplayName("Nombre con etiquetas HTML se escapa en la línea de retiro")
    void nombreEscapado() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, "Casa <b>Luna</b>");
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda: Casa &lt;b&gt;Luna&lt;/b&gt;.")
            .doesNotContain("<b>Luna</b>");
    }

    @Test
    @DisplayName("Pedido sin negocio (ni id): no se trata como plataforma")
    void sinNegocio() {
        Pedido pedido = pedido("LISTO_RETIRO", null, null);
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda. Coordiná el lugar y la hora con la tienda antes de ir.")
            .doesNotContain("Centro Comercial")
            .doesNotContain("waze.com");
    }

    @Test
    @DisplayName("Envío a domicilio: sin nota de retiro")
    void domicilioSinRetiro() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, "Casa Luna 506");
        pedido.setMetodoEnvio(Constants.ENVIO_DOMICILIO);
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .doesNotContain("Retiro en tienda")
            .doesNotContain("Centro Comercial")
            .doesNotContain("waze.com");
    }

    @Test
    @DisplayName("Pedido sin número: asunto con estado y sub sin #null")
    void sinNumero() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, "Casa Luna 506");
        pedido.setNumeroPedido(null);
        assertThat(builder.asunto(pedido)).isEqualTo("Tu pedido está listo para retirar");
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .doesNotContain("#null")
            .contains("Esta es la información actualizada de tu pedido.");
    }

    @Test
    @DisplayName("En preparación con retiro: pasos y nota de retiro de la tienda")
    void enPreparacionRetiro() {
        Pedido pedido = pedido("EN_PREPARACION", 50L, "Casa Luna 506");
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("ya lo está alistando.")
            .contains("Retiro en tienda: Casa Luna 506. Coordiná el lugar y la hora con la tienda antes de ir.")
            .doesNotContain("Centro Comercial")
            .doesNotContain("waze.com");
    }

    @Test
    @DisplayName("Empresa sin id: no se trata como plataforma")
    void empresaSinId() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, "Casa Luna 506");
        pedido.getEmpresa().setId(null);
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda: Casa Luna 506. Coordiná el lugar y la hora con la tienda antes de ir.")
            .doesNotContain("Centro Comercial")
            .doesNotContain("waze.com");
    }

    @Test
    @DisplayName("Nombre con solo espacios: se trata como tienda sin nombre")
    void nombreSoloEspacios() {
        Pedido pedido = pedido("LISTO_RETIRO", 50L, "   ");
        assertThat(builder.buildSeguimientoEstado(pedido, pedido.getUsuarioFinal(), null))
            .contains("Retiro en tienda. Coordiná el lugar y la hora con la tienda antes de ir.")
            .doesNotContain("Retiro en tienda:    .");
    }
}
