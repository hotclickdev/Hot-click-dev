package com.hotclick.service.email;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("EntregaEmailBuilder — entregado, confirmá que lo recibiste y recordatorio (comprador)")
class EntregaEmailBuilderTest {

    private static final String TOKEN = "b".repeat(64);
    private static final String URL_SEGUIMIENTO = "href=\"https://hotclick.test/seguimiento/" + TOKEN + "\"";

    private final EntregaEmailBuilder builder = new EntregaEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static EntregaCorreoDatos datos(boolean envioPropio, String nota) {
        return new EntregaCorreoDatos(31L, "HC-2040", "Sofía", "sofia@ejemplo.test", TOKEN, "Tienda Luna",
            envioPropio, nota, false);
    }

    private static int botones(String html) {
        return html.split("display:inline-block;padding:14px 28px", -1).length - 1; // estilo del botón de EmailLayoutHelper
    }

    @Test
    @DisplayName("Entregado: asunto, saludo con primer nombre, tienda, garantía de 40 días y botón al seguimiento con token")
    void entregado() {
        EntregaCorreoDatos d = datos(false, null);

        assertThat(builder.asuntoEntregado(d)).isEqualTo("Tu pedido #HC-2040 fue entregado");
        assertThat(builder.buildEntregado(d))
            .contains("Hola, Sofía.")
            .contains("Tu pedido #HC-2040 de Tienda Luna quedó marcado como entregado.")
            .contains("Tenés 40 días de garantía desde la entrega.")
            .contains(URL_SEGUIMIENTO)
            .contains("Ver mi pedido")
            .doesNotContain("Mensaje de la tienda")
            .doesNotContain("Confirmar que lo recibí");
    }

    @Test
    @DisplayName("Entregado con nota del negocio: la nota va dentro, como «Mensaje de la tienda»")
    void entregadoConNota() {
        assertThat(builder.buildEntregado(datos(false, "Lo dejamos con el guarda")))
            .contains("Mensaje de la tienda")
            .contains("Lo dejamos con el guarda");
    }

    @Test
    @DisplayName("Confirmá que lo recibiste: asunto, texto de por qué confirmar, aviso de no confirmar si no llegó y botón al seguimiento")
    void confirmarRecibido() {
        EntregaCorreoDatos d = datos(true, null);

        assertThat(builder.asuntoConfirmarRecibido(d)).isEqualTo("¿Recibiste tu pedido #HC-2040? Confirmalo");
        String html = builder.buildConfirmarRecibido(d);
        assertThat(html)
            .contains("Hola, Sofía. Tienda Luna marcó tu pedido #HC-2040 como entregado.")
            .contains("así Tienda Luna recibe el pago de tu compra")
            .contains("no lo confirmes")
            .contains("Confirmar no afecta tu garantía")
            .contains(URL_SEGUIMIENTO)
            .contains("Confirmar que lo recibí")
            .contains("Abrir el correo no confirma nada.")
            // Nunca un enlace que confirme con GET: solo la página de seguimiento.
            .doesNotContain("confirmar-recibido");
    }

    @Test
    @DisplayName("Recordatorio: asunto propio, mismo botón y sin enlace que confirme solo")
    void recordatorio() {
        EntregaCorreoDatos d = datos(true, null);

        assertThat(builder.asuntoRecordatorio(d)).isEqualTo("Te recordamos confirmar tu pedido #HC-2040");
        assertThat(builder.buildRecordatorio(d))
            .contains("Hace unos días Tienda Luna marcó como entregado tu pedido #HC-2040")
            .contains("confirmalo para que Tienda Luna reciba su pago")
            .contains(URL_SEGUIMIENTO)
            .doesNotContain("confirmar-recibido");
    }

    @Test
    @DisplayName("Un solo botón por correo")
    void unSoloBoton() {
        assertThat(botones(builder.buildEntregado(datos(false, "nota")))).isEqualTo(1);
        assertThat(botones(builder.buildConfirmarRecibido(datos(true, "nota")))).isEqualTo(1);
        assertThat(botones(builder.buildRecordatorio(datos(true, null)))).isEqualTo(1);
    }

    @Test
    @DisplayName("Sin token válido el botón cae a «Mis pedidos»")
    void sinToken() {
        EntregaCorreoDatos d = new EntregaCorreoDatos(31L, "HC-1", "Sofía", "s@ejemplo.test", null, "T", true, null, false);
        assertThat(builder.buildConfirmarRecibido(d)).contains("href=\"https://hotclick.test/mis-pedidos\"");
    }

    @Test
    @DisplayName("Sin nombre ni tienda, el texto no deja huecos")
    void sinNombreNiTienda() {
        EntregaCorreoDatos d = new EntregaCorreoDatos(31L, "HC-1", "", "s@ejemplo.test", TOKEN, " ", true, null, false);
        assertThat(builder.buildEntregado(d)).contains("Hola. Tu pedido #HC-1 quedó marcado como entregado.");
        assertThat(builder.buildConfirmarRecibido(d)).contains("Hola. la tienda marcó tu pedido #HC-1");
    }

    @Test
    @DisplayName("Escapa HTML en nombre, tienda, número de pedido y nota")
    void escapaHtml() {
        EntregaCorreoDatos d = new EntregaCorreoDatos(31L, "HC-<1>", "<script>alert(1)</script>", "s@ejemplo.test", TOKEN,
            "<img src=x onerror=alert(1)>", true, "<b>hola</b>", false);

        for (String html : new String[] {
                builder.buildEntregado(d), builder.buildConfirmarRecibido(d), builder.buildRecordatorio(d)}) {
            assertThat(html)
                .doesNotContain("<script>alert(1)</script>")
                .doesNotContain("<img src=x")
                .doesNotContain("HC-<1>")
                .doesNotContain("<b>hola</b>");
        }
        assertThat(builder.buildConfirmarRecibido(d)).contains("&lt;img src=x").contains("&lt;b&gt;hola&lt;/b&gt;");
    }

    @Test
    @DisplayName("El correo al comprador no expone el correo del comprador")
    void sinCorreoEnElCuerpo() {
        assertThat(builder.buildConfirmarRecibido(datos(true, null))).doesNotContain("sofia@ejemplo.test");
    }
}
