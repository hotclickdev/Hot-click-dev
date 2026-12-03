package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Telegram arma la vista previa visitando la URL sin que nadie la toque: en texto de IA va apagada. */
@DisplayName("Telegram: mensajes de IA sin vista previa de enlaces")
class TelegramMensajeIaSinVistaPreviaTest {

    private static final Long CHAT = 900_000_001L;
    private static final String RESPUESTA_OK = "{\"ok\":true,\"result\":{\"message_id\":7}}";

    private static TelegramClienteBotService botFicticio() {
        TelegramClienteBotService bot = new TelegramClienteBotService();
        ReflectionTestUtils.setField(bot, "botToken", "000000:token-ficticio-de-test");
        return bot;
    }

    @Test
    @DisplayName("enviarMensajeIa: sin Markdown y con link_preview_options.is_disabled")
    void iaSinVistaPrevia() {
        TelegramClienteBotService bot = botFicticio();
        RestTemplate rt = (RestTemplate) ReflectionTestUtils.getField(bot, "restTemplate");
        MockRestServiceServer server = MockRestServiceServer.bindTo(rt).build();
        server.expect(requestTo(containsString("/sendMessage")))
            .andExpect(method(HttpMethod.POST))
            .andExpect(content().string(containsString("\"link_preview_options\":{\"is_disabled\":true}")))
            .andExpect(content().string(not(containsString("parse_mode"))))
            .andRespond(withSuccess(RESPUESTA_OK, MediaType.APPLICATION_JSON));

        bot.enviarMensajeIa(CHAT, "Respuesta de la IA", null);

        server.verify();
    }

    @Test
    @DisplayName("Mensajes normales del bot no cambian")
    void normalSinCambios() {
        TelegramClienteBotService bot = botFicticio();
        RestTemplate rt = (RestTemplate) ReflectionTestUtils.getField(bot, "restTemplate");
        MockRestServiceServer server = MockRestServiceServer.bindTo(rt).build();
        server.expect(requestTo(containsString("/sendMessage")))
            .andExpect(content().string(not(containsString("link_preview_options"))))
            .andExpect(content().string(containsString("\"parse_mode\":\"Markdown\"")))
            .andRespond(withSuccess(RESPUESTA_OK, MediaType.APPLICATION_JSON));

        bot.enviarMensaje(CHAT, "Menú");

        server.verify();
    }
}
