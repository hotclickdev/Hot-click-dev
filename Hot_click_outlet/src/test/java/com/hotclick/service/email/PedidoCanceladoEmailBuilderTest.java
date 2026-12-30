package com.hotclick.service.email;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PedidoCanceladoEmailBuilder — el comprador cancela su pedido (G14)")
class PedidoCanceladoEmailBuilderTest {

    private final PedidoCanceladoEmailBuilder builder = new PedidoCanceladoEmailBuilder();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(builder, "layout", new EmailLayoutHelper());
    }

    private static Pedido pedido() {
        Pedido p = new Pedido();
        p.setNumeroPedido("HC-1052");
        return p;
    }

    private static Usuario cliente(String nombre) {
        Usuario u = new Usuario();
        u.setNombre(nombre);
        return u;
    }

    @Test
    @DisplayName("Dice que cancelaste, que no hubo cobro y no ofrece «Intentar de nuevo» ni habla de pago fallido")
    void textoDeCancelacion() {
        assertThat(builder.asunto(pedido())).isEqualTo("Cancelaste tu pedido #HC-1052");
        String html = builder.buildCanceladoPorComprador(pedido(), cliente("Andrea Mora"));
        assertThat(html)
            .contains("Hola, Andrea.")
            .contains("Cancelaste tu pedido #HC-1052. No se te hizo ningún cobro.")
            .contains("Volver a la tienda")
            .doesNotContain("Intentar de nuevo")
            .doesNotContain("No pudimos procesar");
    }

    @Test
    @DisplayName("Escapa el nombre del comprador")
    void escapaNombre() {
        String html = builder.buildCanceladoPorComprador(pedido(), cliente("<b>x</b>"));
        assertThat(html).doesNotContain("<b>x</b>").contains("&lt;b&gt;x&lt;/b&gt;");
    }
}
