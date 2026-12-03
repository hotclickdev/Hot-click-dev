package com.hotclick.sentry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.controller.WebhookController;
import com.hotclick.service.TelegramService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Hallazgo 1 (auditoría 2026-12-01): webhook de Sentry con secreto en header, tiempo constante y fail-closed. */
@DisplayName("Hallazgo 1 | autenticación del webhook de Sentry")
class SentryWebhookAuthTest {

    private static final String SECRETO = "s3cr3t-sentry";
    private static final byte[] CUERPO = "{\"action\":\"created\"}".getBytes(StandardCharsets.UTF_8);

    private static String firma(String secreto, byte[] cuerpo) {
        return new String(SentryWebhookAuth.hmacHex(secreto, cuerpo), StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("sin secreto configurado se rechaza todo (fail-closed)")
    void secretoVacio_rechaza() {
        assertThat(SentryWebhookAuth.autorizado("", "", null, CUERPO)).isFalse();
        assertThat(SentryWebhookAuth.autorizado("", "", firma("x", CUERPO), CUERPO)).isFalse();
        assertThat(SentryWebhookAuth.autorizado(null, "x", null, CUERPO)).isFalse();
        assertThat(SentryWebhookAuth.autorizado("  ", "  ", null, CUERPO)).isFalse();
    }

    @Test
    void headerSecreto() {
        assertThat(SentryWebhookAuth.autorizado(SECRETO, SECRETO, null, CUERPO)).isTrue();
        assertThat(SentryWebhookAuth.autorizado(SECRETO, SECRETO + "x", null, CUERPO)).isFalse();
        assertThat(SentryWebhookAuth.autorizado(SECRETO, null, null, CUERPO)).isFalse();
    }

    @Test
    void firmaHmac() {
        assertThat(SentryWebhookAuth.autorizado(SECRETO, null, firma(SECRETO, CUERPO), CUERPO)).isTrue();
        assertThat(SentryWebhookAuth.autorizado(SECRETO, null, firma(SECRETO, CUERPO).toUpperCase(), CUERPO)).isTrue();
        assertThat(SentryWebhookAuth.autorizado(SECRETO, null, firma("otro", CUERPO), CUERPO)).isFalse();
        byte[] alterado = "{\"action\":\"fatal\"}".getBytes(StandardCharsets.UTF_8);
        assertThat(SentryWebhookAuth.autorizado(SECRETO, null, firma(SECRETO, CUERPO), alterado)).isFalse();
    }

    private MockMvc mvc(SentryWebhookService svc, String secreto) {
        WebhookController c = new WebhookController(mock(TelegramService.class), svc, new ObjectMapper(), "", secreto);
        return MockMvcBuilders.standaloneSetup(c).build();
    }

    @Test
    @DisplayName("?secret= en la query ya no autentica")
    void secretoEnQuery_401() throws Exception {
        SentryWebhookService svc = mock(SentryWebhookService.class);
        mvc(svc, SECRETO).perform(post("/api/webhooks/sentry").param("secret", SECRETO)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isUnauthorized());
        verify(svc, never()).procesar(any());
    }

    @Test
    @DisplayName("secreto vacío en el servidor → 401 aunque el header venga vacío")
    void servidorSinSecreto_401() throws Exception {
        SentryWebhookService svc = mock(SentryWebhookService.class);
        mvc(svc, "").perform(post("/api/webhooks/sentry").header(SentryWebhookAuth.HEADER_SECRETO, "")
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isUnauthorized());
        verify(svc, never()).procesar(any());
    }

    @Test
    @DisplayName("header correcto o firma HMAC correcta → 200 y se procesa")
    void headerOFirma_200() throws Exception {
        SentryWebhookService svc = mock(SentryWebhookService.class);
        MockMvc m = mvc(svc, SECRETO);
        m.perform(post("/api/webhooks/sentry").header(SentryWebhookAuth.HEADER_SECRETO, SECRETO)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isOk());
        m.perform(post("/api/webhooks/sentry").header(SentryWebhookAuth.HEADER_FIRMA, firma(SECRETO, CUERPO))
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isOk());
        verify(svc, org.mockito.Mockito.times(2)).procesar(any());
    }
}
