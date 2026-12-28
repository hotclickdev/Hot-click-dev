package com.hotclick.service.analytics;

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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("Ga4MeasurementProtocolService — purchase sin datos que identifiquen al comprador")
class Ga4MeasurementProtocolServiceTest {

    @Mock RestTemplate restTemplate;

    @Test
    @DisplayName("sin llaves no llama a Google")
    void sinLlavesNoEnvia() {
        new Ga4MeasurementProtocolService(restTemplate, "", "").enviarPurchase(pedido());
        verifyNoInteractions(restTemplate);
    }

    @Test
    @DisplayName("envía el monto con client_id aleatorio y huella del pedido; ni usuario ni número de pedido")
    @SuppressWarnings("unchecked")
    void enviaSinIdentificadores() {
        new Ga4MeasurementProtocolService(restTemplate, "G-TEST", "secreto-de-prueba").enviarPurchase(pedido());

        ArgumentCaptor<HttpEntity<Map<String, Object>>> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForObject(anyString(), captor.capture(), eq(String.class));
        Map<String, Object> body = captor.getValue().getBody();
        assertThat(body).isNotNull();
        assertThat(UUID.fromString(String.valueOf(body.get("client_id")))).isNotNull();
        assertThat(body).doesNotContainKey("user_id");
        assertThat(body.toString()).doesNotContain("uid.42").doesNotContain("HC-99").doesNotContain("no-enviar@example.com");
        Map<String, Object> params = (Map<String, Object>) ((List<Map<String, Object>>) body.get("events")).get(0).get("params");
        assertThat(params.get("value")).isEqualTo(8500);
        assertThat(String.valueOf(params.get("transaction_id"))).matches("[0-9a-f]{32}");
        assertThat(String.valueOf(params.get("transaction_id"))).doesNotContain("HC-99");
    }

    @Test
    @DisplayName("el mismo pedido da el mismo transaction_id (reintentos no duplican) y pedidos distintos cambian")
    void transactionIdEstablePorPedido() {
        Ga4MeasurementProtocolService svc = new Ga4MeasurementProtocolService(restTemplate, "G-TEST", "secreto-de-prueba");
        Pedido p1 = pedido();
        Pedido p2 = pedido();
        p2.setNumeroPedido("HC-100");

        svc.enviarPurchase(p1);
        svc.enviarPurchase(p1);
        svc.enviarPurchase(p2);

        ArgumentCaptor<HttpEntity<Map<String, Object>>> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate, org.mockito.Mockito.times(3)).postForObject(anyString(), captor.capture(), eq(String.class));
        String id0 = transactionId(captor.getAllValues().get(0));
        String id1 = transactionId(captor.getAllValues().get(1));
        String id2 = transactionId(captor.getAllValues().get(2));
        assertThat(id0).isEqualTo(id1).isNotEqualTo(id2);
        assertThat(String.valueOf(captor.getAllValues().get(0).getBody().get("client_id")))
            .isNotEqualTo(String.valueOf(captor.getAllValues().get(1).getBody().get("client_id")));
    }

    @SuppressWarnings("unchecked")
    private static String transactionId(HttpEntity<Map<String, Object>> entity) {
        Map<String, Object> body = entity.getBody();
        Map<String, Object> params = (Map<String, Object>) ((List<Map<String, Object>>) body.get("events")).get(0).get("params");
        return String.valueOf(params.get("transaction_id"));
    }

    private static Pedido pedido() {
        Usuario user = new Usuario();
        user.setId(42L);
        user.setCorreo("no-enviar@example.com");
        Pedido p = new Pedido();
        p.setNumeroPedido("HC-99");
        p.setTotalPedido(8500);
        p.setUsuarioFinal(user);
        return p;
    }
}
