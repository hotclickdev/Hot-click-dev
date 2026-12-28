package com.hotclick.service.analytics;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("PostHogCaptureService — pedido_pagado sin datos que identifiquen al comprador")
class PostHogCaptureServiceTest {

    @Mock RestTemplate restTemplate;

    @Test
    @DisplayName("sin token no llama a PostHog")
    void sinTokenNoEnvia() {
        PostHogCaptureService svc = new PostHogCaptureService(restTemplate, "", "https://us.i.posthog.com");
        svc.capturarPedidoPagado(pedido(null), null);
        verifyNoInteractions(restTemplate);
    }

    @Test
    @DisplayName("envía monto e identificador aleatorio; ni usuario, ni número de pedido, ni correo")
    @SuppressWarnings("unchecked")
    void enviaSinPii() {
        PostHogCaptureService svc = new PostHogCaptureService(restTemplate, "phc_test", "https://us.i.posthog.com/");
        Usuario user = new Usuario();
        user.setId(42L);
        user.setCorreo("no-enviar@example.com");
        Pago pago = new Pago();
        pago.setProveedor("STRIPE");

        svc.capturarPedidoPagado(pedido(user), pago);

        ArgumentCaptor<HttpEntity<Map<String, Object>>> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForObject(eq("https://us.i.posthog.com/capture/"), captor.capture(), eq(String.class));
        Map<String, Object> body = captor.getValue().getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("event")).isEqualTo("pedido_pagado");
        String distinctId = String.valueOf(body.get("distinct_id"));
        assertThat(UUID.fromString(distinctId)).isNotNull(); // aleatorio: no es el id del usuario ni el pedido
        assertThat(body.toString()).doesNotContain("no-enviar@example.com").doesNotContain("HC-99");
        Map<String, Object> props = (Map<String, Object>) body.get("properties");
        assertThat(props.get("monto")).isEqualTo(8500);
        assertThat(props.get("proveedor")).isEqualTo("STRIPE");
        assertThat(props.get("$process_person_profile")).isEqualTo(false);
        assertThat(props).doesNotContainKeys("correo", "pedido_id", "usuario_id");
    }

    @Test
    @DisplayName("cada envío lleva un identificador distinto: dos compras del mismo usuario no se relacionan")
    @SuppressWarnings("unchecked")
    void identificadorNoSeRepite() {
        PostHogCaptureService svc = new PostHogCaptureService(restTemplate, "phc_test", "https://us.i.posthog.com");
        Usuario user = new Usuario();
        user.setId(42L);

        svc.capturarPedidoPagado(pedido(user), null);
        svc.capturarPedidoPagado(pedido(user), null);

        ArgumentCaptor<HttpEntity<Map<String, Object>>> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate, times(2)).postForObject(eq("https://us.i.posthog.com/capture/"), captor.capture(), eq(String.class));
        assertThat(captor.getAllValues().get(0).getBody().get("distinct_id"))
            .isNotEqualTo(captor.getAllValues().get(1).getBody().get("distinct_id"));
    }

    private static Pedido pedido(Usuario user) {
        Pedido p = new Pedido();
        p.setNumeroPedido("HC-99");
        p.setTotalPedido(8500);
        p.setOrigen("ONLINE");
        p.setUsuarioFinal(user);
        return p;
    }
}
