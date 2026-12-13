package com.hotclick.service.onvo.cuenta;

import org.springframework.http.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/** Cliente real. Sin llave lanza {@link OnvoNoConfiguradoException}: fail-closed, sin ids inventados. */
public class OnvoCuentaConectadaHttpClient implements OnvoCuentaConectadaClient {

    static final String API_BASE = com.hotclick.service.onvo.OnvoApiBase.PRODUCCION;

    private final RestTemplate restTemplate;
    private final String secretKey;
    private final String apiBase;

    public OnvoCuentaConectadaHttpClient(RestTemplate restTemplate, String secretKey) {
        this(restTemplate, secretKey, API_BASE);
    }

    /** {@code apiBase} ya viene resuelta por {@link com.hotclick.service.onvo.OnvoApiBase#resolver}. */
    public OnvoCuentaConectadaHttpClient(RestTemplate restTemplate, String secretKey, String apiBase) {
        this.restTemplate = restTemplate;
        this.secretKey = secretKey;
        this.apiBase = apiBase == null || apiBase.isBlank() ? API_BASE : apiBase;
    }

    @Override
    public CuentaCreada crear(String businessName) {
        Map<?, ?> r = exchange("/connected-accounts", HttpMethod.POST, Map.of("businessName", businessName));
        String id = texto(r, "id");
        String url = texto(r, "onboardingUrl");
        if (id == null) throw new IllegalStateException("ONVO no devolvió id de cuenta conectada");
        return new CuentaCreada(id, texto(r, "status"), url);
    }

    @Override
    public CuentaEstado consultar(String accountId) {
        Map<?, ?> r = exchange("/connected-accounts/" + accountId, HttpMethod.GET, null);
        return new CuentaEstado(texto(r, "id"), texto(r, "status"));
    }

    @Override
    public String regenerarOnboarding(String accountId) {
        try {
            Map<?, ?> r = exchange("/connected-accounts/" + accountId + "/onboarding-link", HttpMethod.POST, Map.of());
            return texto(r, "onboardingUrl");
        } catch (HttpClientErrorException.Conflict e) {
            throw new OnboardingCompletadoException("Onboarding ya completado");
        }
    }

    @Override
    public void actualizarComision(String accountId, java.math.BigDecimal porcentaje) {
        if (accountId == null || !accountId.matches("[A-Za-z0-9_]{1,100}")) {
            throw new IllegalArgumentException("Id de cuenta conectada inválido");
        }
        Map<?, ?> r = exchange("/connected-accounts/" + accountId, HttpMethod.POST,
            Map.of("marketplaceAppFee", porcentaje.setScale(2, java.math.RoundingMode.HALF_UP)));
        Object fee = r.get("marketplaceAppFee");
        // Fail-closed: ONVO tiene que devolver el valor y ser el mismo que se envió; sin eso no se da por sincronizado.
        if (fee == null) {
            throw new IllegalStateException("ONVO no confirmó la comisión (respuesta sin marketplaceAppFee)");
        }
        BigDecimalConfirmacion.exigirIgual(fee, porcentaje);
    }

    @Override
    public boolean isSimulado() { return false; }

    private Map<?, ?> exchange(String path, HttpMethod metodo, Object body) {
        if (secretKey == null || secretKey.isBlank()) {
            throw new OnvoNoConfiguradoException("ONVO sin ONVO_SECRET_KEY");
        }
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(secretKey);
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        ResponseEntity<Map> resp = restTemplate.exchange(apiBase + path, metodo, new HttpEntity<>(body, h), Map.class);
        return resp.getBody() != null ? resp.getBody() : Map.of();
    }

    private static String texto(Map<?, ?> m, String k) {
        Object v = m.get(k);
        return v == null || String.valueOf(v).isBlank() ? null : String.valueOf(v);
    }

    private static final class BigDecimalConfirmacion {
        static void exigirIgual(Object devuelto, java.math.BigDecimal enviado) {
            java.math.BigDecimal v;
            try {
                v = new java.math.BigDecimal(String.valueOf(devuelto));
            } catch (NumberFormatException e) {
                throw new IllegalStateException("ONVO devolvió una comisión ilegible");
            }
            if (v.compareTo(enviado) != 0) {
                throw new IllegalStateException("ONVO devolvió una comisión distinta a la enviada");
            }
        }
    }
}
