package com.hotclick.service.email;

import com.hotclick.model.EncargoPersonalizado;
import com.hotclick.service.ResendEmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("EncargoEmailSender — el asunto muestra el nombre del producto sin escapar")
class EncargoEmailSenderTest {

    private final ResendEmailService correo = mock(ResendEmailService.class);
    private final EncargoEmailSender sender = new EncargoEmailSender();
    private EncargoPersonalizado encargo;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(sender, "resendEmailService", correo);
        ReflectionTestUtils.setField(sender, "layout", new EmailLayoutHelper());
        ReflectionTestUtils.setField(sender, "appUrl", "https://hotclick.lat");
        encargo = new EncargoPersonalizado();
        encargo.setEmail("cliente@ejemplo.com");
        encargo.setNombreCliente("Andrea Mora");
        encargo.setProductoNombre("Taza & <b>plato</b>");
        encargo.setTokenPublico("tok");
    }

    private String asuntoDeLaUltimaLlamada() {
        ArgumentCaptor<String> asunto = ArgumentCaptor.forClass(String.class);
        verify(correo, org.mockito.Mockito.atLeastOnce()).send(anyString(), asunto.capture(), contains("<html"));
        return asunto.getAllValues().get(asunto.getAllValues().size() - 1);
    }

    @Test
    @DisplayName("Los cinco correos usan el nombre original en el asunto y el escapado en el cuerpo")
    void asuntoConNombreOriginal() {
        sender.notificarNuevoEncargoAlArtista("artista@ejemplo.com", "Artista", encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Nuevo encargo — Taza & <b>plato</b>");

        encargo.setPrecioCotizado(5000);
        sender.notificarEncargoAprobado(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Encargo aprobado — Taza & <b>plato</b>");

        sender.notificarEncargoRechazado(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Actualización de tu encargo — Taza & <b>plato</b>");

        sender.notificarEncargoRecibidoCliente(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Recibimos tu encargo — Taza & <b>plato</b>");

        sender.notificarEncargoVencido(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Cotización vencida — Taza & <b>plato</b>");
    }

    @Test
    @DisplayName("Producto nulo: el asunto queda bien escrito, sin null ni guion suelto")
    void productoNulo() {
        encargo.setProductoNombre(null);
        sender.notificarNuevoEncargoAlArtista("artista@ejemplo.com", "Artista", encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Nuevo encargo");

        sender.notificarEncargoAprobado(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Encargo aprobado");
    }

    @Test
    @DisplayName("Producto con salto de línea: el asunto lo convierte en un espacio")
    void productoConSaltoDeLinea() {
        encargo.setProductoNombre("Taza\n& plato");
        sender.notificarEncargoAprobado(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Encargo aprobado — Taza & plato");
    }

    @Test
    @DisplayName("Nombre muy largo: el asunto se recorta a 120 caracteres")
    void nombreMuyLargo() {
        encargo.setProductoNombre("P".repeat(200));
        sender.notificarEncargoAprobado(encargo);
        assertThat(asuntoDeLaUltimaLlamada()).isEqualTo("Encargo aprobado — " + "P".repeat(120));
    }

    @Test
    @DisplayName("El cuerpo sigue escapando el nombre del producto")
    void cuerpoEscapado() {
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        sender.notificarEncargoAprobado(encargo);
        verify(correo).send(anyString(), anyString(), html.capture());
        assertThat(html.getValue()).contains("Taza &amp; &lt;b&gt;plato&lt;/b&gt;");
    }
}
