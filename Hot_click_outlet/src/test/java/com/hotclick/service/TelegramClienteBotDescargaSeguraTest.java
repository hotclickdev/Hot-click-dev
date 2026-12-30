package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * descargarArchivo: file_path con caracteres peligrosos se rechaza sin descargar,
 * y el stream de descarga no supera nunca maxBytes aunque la respuesta mienta.
 */
@DisplayName("Telegram: descarga de archivos endurecida")
class TelegramClienteBotDescargaSeguraTest {

    private static final String FILE_ID = "fid123";

    private static TelegramClienteBotService botConServidores(RestTemplate[] rtSalida,
                                                              RestTemplate[] descargaSalida) {
        TelegramClienteBotService bot = new TelegramClienteBotService();
        ReflectionTestUtils.setField(bot, "botToken", "000000:token-ficticio-de-test");
        rtSalida[0] = (RestTemplate) ReflectionTestUtils.getField(bot, "restTemplate");
        descargaSalida[0] = (RestTemplate) ReflectionTestUtils.getField(bot, "descargaTemplate");
        return bot;
    }

    private static String getFileOk(String filePath, String fileSizeJson) {
        return "{\"ok\":true,\"result\":{\"file_id\":\"" + FILE_ID + "\","
                + fileSizeJson + "\"file_path\":\"" + filePath + "\"}}";
    }

    @ParameterizedTest
    @ValueSource(strings = {"photos/file_1?x=y", "photos/fi#le_1", "photos\\\\file_1", "photos/file%201"})
    @DisplayName("file_path con ?, #, \\ o % se rechaza sin descargar")
    void filePathPeligroso(String filePath) {
        RestTemplate[] rt = new RestTemplate[1];
        RestTemplate[] dl = new RestTemplate[1];
        TelegramClienteBotService bot = botConServidores(rt, dl);
        MockRestServiceServer server = MockRestServiceServer.bindTo(rt[0]).build();
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/getFile")))
            .andRespond(withSuccess(getFileOk(filePath, "\"file_size\":10,"), MediaType.APPLICATION_JSON));

        assertNull(bot.descargarArchivo(FILE_ID, 1024));
        server.verify();
    }

    @Test
    @DisplayName("Respuesta sin file_size confiable: aborta antes de descargar")
    void sinFileSize() {
        RestTemplate[] rt = new RestTemplate[1];
        RestTemplate[] dl = new RestTemplate[1];
        TelegramClienteBotService bot = botConServidores(rt, dl);
        MockRestServiceServer server = MockRestServiceServer.bindTo(rt[0]).build();
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/getFile")))
            .andRespond(withSuccess(getFileOk("photos/file_1", ""), MediaType.APPLICATION_JSON));

        assertNull(bot.descargarArchivo(FILE_ID, 1024));
        server.verify();
    }

    @Test
    @DisplayName("Cuerpo mayor a maxBytes con file_size mentiroso: null, sin cargar en memoria")
    void cuerpoMayorAlTope() {
        RestTemplate[] rt = new RestTemplate[1];
        RestTemplate[] dl = new RestTemplate[1];
        TelegramClienteBotService bot = botConServidores(rt, dl);
        MockRestServiceServer serverGet = MockRestServiceServer.bindTo(rt[0]).build();
        serverGet.expect(requestTo(org.hamcrest.Matchers.containsString("/getFile")))
            .andRespond(withSuccess(getFileOk("photos/file_1", "\"file_size\":10,"), MediaType.APPLICATION_JSON));
        byte[] grande = new byte[60];
        MockRestServiceServer serverDl = MockRestServiceServer.bindTo(dl[0]).build();
        serverDl.expect(requestTo(org.hamcrest.Matchers.containsString("/file_1")))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withSuccess(grande, MediaType.APPLICATION_OCTET_STREAM));

        assertNull(bot.descargarArchivo(FILE_ID, 50));
        serverGet.verify();
        serverDl.verify();
    }

    @Test
    @DisplayName("Descarga dentro del límite devuelve los bytes")
    void dentroDelTope() {
        RestTemplate[] rt = new RestTemplate[1];
        RestTemplate[] dl = new RestTemplate[1];
        TelegramClienteBotService bot = botConServidores(rt, dl);
        MockRestServiceServer serverGet = MockRestServiceServer.bindTo(rt[0]).build();
        serverGet.expect(requestTo(org.hamcrest.Matchers.containsString("/getFile")))
            .andRespond(withSuccess(getFileOk("photos/file_1", "\"file_size\":10,"), MediaType.APPLICATION_JSON));
        byte[] contenido = new byte[40];
        MockRestServiceServer serverDl = MockRestServiceServer.bindTo(dl[0]).build();
        serverDl.expect(requestTo(org.hamcrest.Matchers.containsString("/file_1")))
            .andRespond(withSuccess(contenido, MediaType.APPLICATION_OCTET_STREAM));

        byte[] resultado = bot.descargarArchivo(FILE_ID, 50);

        assertEquals(40, resultado.length);
        serverGet.verify();
        serverDl.verify();
    }
}
