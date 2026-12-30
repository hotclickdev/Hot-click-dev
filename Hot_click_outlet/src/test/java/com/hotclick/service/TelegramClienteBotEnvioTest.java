package com.hotclick.service;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.service.telegram.TelegramTurno;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * El mensaje del bot del negocio debe llegar aunque Telegram rechace la edición del panel,
 * el formato o el largo. RestTemplate simulado (MockRestServiceServer y Mockito).
 */
@DisplayName("TelegramClienteBotService: el mensaje llega aunque falle la edición o el formato")
class TelegramClienteBotEnvioTest {

    private static final Long CHAT = 900_000_002L;
    private static final String OK_77 = "{\"ok\":true,\"result\":{\"message_id\":77}}";
    private static final String OK_78 = "{\"ok\":true,\"result\":{\"message_id\":78}}";
    private static final String OK_79 = "{\"ok\":true,\"result\":{\"message_id\":79}}";
    private static final String FORMATO_RECHAZADO =
            "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: can't parse entities\"}";
    private static final String SIN_CAMBIOS =
            "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: message is not modified\"}";

    private MockRestServiceServer server;

    @AfterEach
    void cerrarTurno() {
        TelegramTurno.cerrarYTomarSiDirty();
    }

    private static TelegramClienteBotService bot() {
        TelegramClienteBotService bot = new TelegramClienteBotService();
        ReflectionTestUtils.setField(bot, "botToken", "000000:token-ficticio-de-test");
        return bot;
    }

    private MockRestServiceServer servidor(TelegramClienteBotService bot) {
        RestTemplate rt = (RestTemplate) ReflectionTestUtils.getField(bot, "restTemplate");
        return MockRestServiceServer.bindTo(rt).build();
    }

    private static TelegramVinculacion vinculacion(Long panelId) {
        TelegramVinculacion v = new TelegramVinculacion();
        v.setChatId(CHAT);
        v.setPanelMessageId(panelId);
        return v;
    }

    private static List<List<Map<String, Object>>> teclado() {
        return List.of(List.of(TelegramClienteBotService.boton("Ver", "ver:1")));
    }

    @Test
    @DisplayName("Edición correcta: solo editMessageText y deleteMessage, sin mensaje nuevo")
    void edicionCorrecta() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        TelegramTurno.abrir(vinculacion(55L), 55L, 66L);
        server.expect(requestTo(containsString("/editMessageText")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("\"message_id\":55")))
                .andRespond(withSuccess(OK_77, MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/deleteMessage")))
                .andExpect(content().string(containsString("\"message_id\":66")))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        bot.enviarMensaje(CHAT, "Texto actualizado", null);

        server.verify();
    }

    @Test
    @DisplayName("Edición rechazada con 400: publica mensaje nuevo, lo recuerda como panel y borra la entrada")
    void panelRechazadoPublicaNuevo() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        TelegramVinculacion v = vinculacion(55L);
        TelegramTurno.abrir(v, 55L, 66L);
        server.expect(requestTo(containsString("/editMessageText")))
                .andRespond(withBadRequest().body(
                        "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: message to edit not found\"}"));
        server.expect(requestTo(containsString("/sendMessage")))
                .andExpect(content().string(containsString("\"text\":\"Texto actualizado\"")))
                .andRespond(withSuccess(OK_78, MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/deleteMessage")))
                .andExpect(content().string(containsString("\"message_id\":66")))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        bot.enviarMensaje(CHAT, "Texto actualizado", null);

        server.verify();
        assertThat(v.getPanelMessageId()).isEqualTo(78L);
    }

    @Test
    @DisplayName("«message is not modified»: el panel ya muestra ese texto, no publica otro")
    void sinCambiosNoPublicaOtro() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        TelegramTurno.abrir(vinculacion(55L), 55L, null);
        server.expect(requestTo(containsString("/editMessageText")))
                .andRespond(withBadRequest().body(SIN_CAMBIOS));

        bot.enviarMensaje(CHAT, "El mismo texto", null);

        server.verify();
    }

    @Test
    @DisplayName("Formato rechazado al editar: reintenta el editMessageText sin parse_mode")
    void formatoRechazadoAlEditar() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        TelegramTurno.abrir(vinculacion(55L), 55L, null);
        server.expect(requestTo(containsString("/editMessageText")))
                .andExpect(content().string(containsString("\"parse_mode\":\"Markdown\"")))
                .andRespond(withBadRequest().body(FORMATO_RECHAZADO));
        server.expect(requestTo(containsString("/editMessageText")))
                .andExpect(content().string(not(containsString("parse_mode"))))
                .andRespond(withSuccess(OK_77, MediaType.APPLICATION_JSON));

        bot.enviarMensaje(CHAT, "*texto* con _markdown_", null);

        server.verify();
    }

    @Test
    @DisplayName("Reintento sin Markdown rechazado con otro 400: publica mensaje nuevo")
    void reintentoRechazadoPublicaNuevo() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        TelegramVinculacion v = vinculacion(55L);
        TelegramTurno.abrir(v, 55L, 66L);
        server.expect(requestTo(containsString("/editMessageText")))
                .andRespond(withBadRequest().body(FORMATO_RECHAZADO));
        server.expect(requestTo(containsString("/editMessageText")))
                .andRespond(withBadRequest().body(
                        "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: message to edit not found\"}"));
        server.expect(requestTo(containsString("/sendMessage")))
                .andExpect(content().string(containsString("\"text\":\"Texto actualizado\"")))
                .andRespond(withSuccess(OK_78, MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/deleteMessage")))
                .andExpect(content().string(containsString("\"message_id\":66")))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        bot.enviarMensaje(CHAT, "Texto actualizado", null);

        server.verify();
        assertThat(v.getPanelMessageId()).isEqualTo(78L);
    }

    @Test
    @DisplayName("Formato rechazado al publicar: reintenta el sendMessage sin parse_mode")
    void formatoRechazadoAlPublicar() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        server.expect(requestTo(containsString("/sendMessage")))
                .andExpect(content().string(containsString("\"parse_mode\":\"Markdown\"")))
                .andRespond(withBadRequest().body(FORMATO_RECHAZADO));
        server.expect(requestTo(containsString("/sendMessage")))
                .andExpect(content().string(not(containsString("parse_mode"))))
                .andRespond(withSuccess(OK_77, MediaType.APPLICATION_JSON));

        bot.enviarMensaje(CHAT, "*texto* con _markdown_", null);

        server.verify();
    }

    @Test
    @DisplayName("Texto de 9000 caracteres: sale en partes y el teclado solo va en la última")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void textoLargoEnPartes() {
        TelegramClienteBotService bot = bot();
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.postForObject(anyString(), any(), eq(String.class)))
                .thenReturn(OK_77)
                .thenReturn(OK_78)
                .thenReturn(OK_79);
        ReflectionTestUtils.setField(bot, "restTemplate", rt);
        String texto = "linea con detalle\n".repeat(500);

        bot.enviarMensaje(CHAT, texto, teclado());

        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rt, times(3)).postForObject(anyString(), captor.capture(), eq(String.class));
        StringBuilder unido = new StringBuilder();
        List<Map<String, Object>> cuerpos = new ArrayList<>();
        for (HttpEntity llamada : captor.getAllValues()) {
            Map<String, Object> cuerpo = (Map<String, Object>) llamada.getBody();
            cuerpos.add(cuerpo);
            unido.append((String) cuerpo.get("text"));
        }
        assertThat(unido.toString()).isEqualTo(texto);
        for (Map<String, Object> cuerpo : cuerpos) {
            assertThat(((String) cuerpo.get("text")).length()).isLessThanOrEqualTo(4096);
        }
        assertThat(cuerpos.get(0)).doesNotContainKey("reply_markup");
        assertThat(cuerpos.get(1)).doesNotContainKey("reply_markup");
        assertThat(cuerpos.get(2)).containsKey("reply_markup");
    }

    @Test
    @DisplayName("Texto largo con emoji: el corte no parte el emoji")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void textoLargoNoParteEmoji() {
        TelegramClienteBotService bot = bot();
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.postForObject(anyString(), any(), eq(String.class)))
                .thenReturn(OK_77)
                .thenReturn(OK_78);
        ReflectionTestUtils.setField(bot, "restTemplate", rt);
        // Sin espacios cerca del límite: el corte se ve obligado a esquivar el emoji.
        String texto = "a".repeat(4080) + "\uD83D\uDE00".repeat(10) + "b".repeat(500);

        bot.enviarMensaje(CHAT, texto, null);

        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rt, times(2)).postForObject(anyString(), captor.capture(), eq(String.class));
        List<String> partes = new ArrayList<>();
        for (HttpEntity llamada : captor.getAllValues()) {
            partes.add((String) ((Map<String, Object>) llamada.getBody()).get("text"));
        }
        String parte1 = partes.get(0);
        String parte2 = partes.get(1);
        assertThat(parte1.length()).isLessThanOrEqualTo(4096);
        assertThat(parte2.length()).isLessThanOrEqualTo(4096);
        assertThat(parte1 + parte2).isEqualTo(texto);
        // Ninguna parte corta un emoji: la parte 1 no termina dentro de un par suplente
        // y la parte 2 no empieza con la mitad de un emoji.
        assertThat(Character.isHighSurrogate(parte1.charAt(parte1.length() - 1))).isFalse();
        assertThat(Character.isLowSurrogate(parte2.charAt(0))).isFalse();
    }

    @Test
    @DisplayName("Texto largo con emoji ZWJ: el corte no deja el ZWJ en la parte siguiente")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void textoLargoNoParteEmojiZwj() {
        TelegramClienteBotService bot = bot();
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.postForObject(anyString(), any(), eq(String.class)))
                .thenReturn(OK_77)
                .thenReturn(OK_78);
        ReflectionTestUtils.setField(bot, "restTemplate", rt);
        // El corte cae justo después de 👨 y antes del ZWJ de 👨‍👩: no debe partir la secuencia.
        String texto = "a".repeat(4094) + "\uD83D\uDC68\u200D\uD83D\uDC69" + "b".repeat(500);

        bot.enviarMensaje(CHAT, texto, null);

        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rt, times(2)).postForObject(anyString(), captor.capture(), eq(String.class));
        String parte1 = (String) ((Map<String, Object>) captor.getAllValues().get(0).getBody()).get("text");
        String parte2 = (String) ((Map<String, Object>) captor.getAllValues().get(1).getBody()).get("text");
        assertThat(parte1 + parte2).isEqualTo(texto);
        assertThat(Character.isLowSurrogate(parte1.charAt(parte1.length() - 1))).isFalse();
        assertThat(parte2.charAt(0)).isNotEqualTo('\u200D');
    }

    @Test
    @DisplayName("Tiempo agotado: no repite el envío")
    void tiempoAgotadoSinRepeticion() {
        TelegramClienteBotService bot = bot();
        server = servidor(bot);
        server.expect(requestTo(containsString("/sendMessage")))
                .andRespond(withException(new java.io.IOException("tiempo agotado")));

        bot.enviarMensaje(CHAT, "Mensaje que no debe repetirse", null);

        server.verify();
    }
}
