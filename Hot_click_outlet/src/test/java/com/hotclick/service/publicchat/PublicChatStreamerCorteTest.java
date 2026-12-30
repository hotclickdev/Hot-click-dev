package com.hotclick.service.publicchat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import com.hotclick.service.ai.FiltroSalidaIa;
import com.hotclick.service.ai.UsoTokens;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * El visitante puede cerrar el chat a mitad de la respuesta y Claude puede responder con error:
 * hay que dejar de leer, cerrar el stream y registrar el consumo una sola vez.
 */
@DisplayName("PublicChatClaudeStreamer — corte por desconexión y estado de error")
class PublicChatStreamerCorteTest {

    private static final String MESSAGE_START = "data: {\"type\":\"message_start\",\"message\":{\"usage\":"
        + "{\"input_tokens\":25,\"output_tokens\":1,\"cache_read_input_tokens\":0,\"cache_creation_input_tokens\":0}}}";

    private final ObjectMapper om = new ObjectMapper();
    private final ClaudeUsoRegistrador usoRegistrador = mock(ClaudeUsoRegistrador.class);
    private final PublicChatClaudeStreamer streamer = new PublicChatClaudeStreamer(om,
        new PublicChatPromptBuilder(), mock(PublicChatMockResponses.class), usoRegistrador,
        FiltroSalidaIa.porDefecto());

    @Test
    @DisplayName("Si el visitante se va a mitad, se deja de leer, se cierra el stream y no llega done")
    void desconectadoAMitadCortaLectura() throws Exception {
        AtomicInteger envios = new AtomicInteger();
        SseEmitter emitter = emitterQueFallaDespuesDe(1, envios);
        AtomicInteger leidas = new AtomicInteger();
        AtomicBoolean cerrado = new AtomicBoolean(false);
        Stream<String> lineas = Stream.of(MESSAGE_START,
                delta("Hola, bienvenido a Tienda. ¿Qué buscás? "),
                delta("Tenemos lámparas de pie y mesas para el hogar. "),
                delta("También hay sillas y estanterías en oferta. "),
                delta("¿Querés que te muestre las promociones de la semana?"))
            .peek(l -> leidas.incrementAndGet())
            .onClose(() -> cerrado.set(true));

        streamer.enviarDeltas(LoggerFactory.getLogger(getClass()), emitter, 1L, lineas,
            List.of(), "respaldo", false);

        assertThat(leidas.get()).isLessThan(5);
        assertThat(cerrado).isTrue();
        assertThat(textoEnviado(emitter)).contains("Hola, bienvenido a Tienda").doesNotContain("promociones");
        assertThat(eventos(emitter)).noneMatch(e -> e.contains("event:done"));
        verify(emitter).complete();
    }

    @Test
    @DisplayName("Al cortar por desconexión el consumo acumulado se registra una sola vez")
    void consumoRegistradoUnaVezAlCortar() throws Exception {
        AtomicInteger envios = new AtomicInteger();
        SseEmitter emitter = emitterQueFallaDespuesDe(1, envios);
        Stream<String> lineas = Stream.of(MESSAGE_START,
            delta("Hola, bienvenido a Tienda. ¿Qué buscás? "),
            delta("Tenemos lámparas de pie y mesas para el hogar. "),
            delta("También hay sillas y estanterías en oferta. "),
            delta("¿Querés que te muestre las promociones de la semana?"));

        streamer.enviarDeltas(LoggerFactory.getLogger(getClass()), emitter, 1L, lineas,
            List.of(), "respaldo", false);

        ArgumentCaptor<UsoTokens> captor = ArgumentCaptor.forClass(UsoTokens.class);
        verify(usoRegistrador, times(1)).registrar(eq(1L), captor.capture());
        assertThat(captor.getValue().entrada()).isEqualTo(25);
    }

    @Test
    @DisplayName("Un estado distinto de 200 envía el respaldo y done, cierra las líneas y no registra consumo")
    void estadoErrorMandaRespaldoSinConsumo() throws Exception {
        AtomicInteger leidas = new AtomicInteger();
        AtomicBoolean cerrado = new AtomicBoolean(false);
        Stream<String> lineas = Stream.of(MESSAGE_START, delta("nunca se lee"))
            .peek(l -> leidas.incrementAndGet())
            .onClose(() -> cerrado.set(true));
        HttpResponse<Stream<String>> response = respuestaConEstado(429, lineas);
        SseEmitter emitter = mock(SseEmitter.class);

        streamer.procesarRespuesta(LoggerFactory.getLogger(getClass()), emitter, 1L, response,
            List.of(), "Respuesta de respaldo", false, contexto());

        assertThat(leidas.get()).isZero();
        assertThat(cerrado).isTrue();
        assertThat(textoEnviado(emitter)).contains("Respuesta de respaldo").doesNotContain("nunca se lee");
        assertThat(eventos(emitter)).anyMatch(e -> e.contains("event:done"));
        verify(usoRegistrador, never()).registrar(anyLong(), any(UsoTokens.class));
    }

    @Test
    @DisplayName("La respuesta normal no cambia: texto completo, done y sin respaldo")
    void respuestaNormalSinCambios() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        Stream<String> lineas = Stream.of(MESSAGE_START,
            delta("La lámpara de pie cuesta "),
            delta("₡25.000. ¿La agregamos al carrito? "));

        streamer.enviarDeltas(LoggerFactory.getLogger(getClass()), emitter, 1L, lineas,
            List.of(), "respaldo", false);

        assertThat(textoEnviado(emitter))
            .contains("La lámpara de pie cuesta ₡25.000. ¿La agregamos al carrito?")
            .doesNotContain("respaldo");
        assertThat(eventos(emitter)).anyMatch(e -> e.contains("event:done"));
        verify(usoRegistrador, times(1)).registrar(eq(1L), any(UsoTokens.class));
    }

    @Test
    @DisplayName("Si el visitante se desconecta justo al cerrar el filtro, no llega done ni respaldo")
    void desconectadoAlCerrarNoMandaDoneNiRespaldo() throws Exception {
        AtomicInteger envios = new AtomicInteger();
        SseEmitter emitter = emitterQueFallaDespuesDe(0, envios);
        AtomicBoolean cerrado = new AtomicBoolean(false);
        Stream<String> lineas = Stream.of(MESSAGE_START, delta("El precio es ₡25.000"))
            .onClose(() -> cerrado.set(true));

        streamer.enviarDeltas(LoggerFactory.getLogger(getClass()), emitter, 1L, lineas,
            List.of(), "respaldo", false);

        assertThat(cerrado).isTrue();
        assertThat(textoEnviado(emitter)).doesNotContain("respaldo");
        assertThat(eventos(emitter)).noneMatch(e -> e.contains("event:done"));
        verify(emitter).complete();
    }

    @Test
    @DisplayName("Si el stream no tiene líneas, responde con el respaldo y no explota")
    void lineasNulasUsaRespaldo() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);

        streamer.enviarDeltas(LoggerFactory.getLogger(getClass()), emitter, 1L, null,
            List.of(), "Respuesta de respaldo", false);

        assertThat(textoEnviado(emitter)).contains("Respuesta de respaldo");
        assertThat(eventos(emitter)).anyMatch(e -> e.contains("event:done"));
    }

    /** Emisor cuyo send falla a partir del envío n-ésimo: el visitante ya no está conectado. */
    private SseEmitter emitterQueFallaDespuesDe(int enviosBuenos, AtomicInteger contador) throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        doAnswer(inv -> {
            if (contador.incrementAndGet() > enviosBuenos) throw new IllegalStateException("conexión cerrada");
            return null;
        }).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
        return emitter;
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<Stream<String>> respuestaConEstado(int estado, Stream<String> lineas) {
        HttpResponse<Stream<String>> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(estado);
        when(response.body()).thenReturn(lineas);
        return response;
    }

    private FiltroSalidaIa.Contexto contexto() {
        return PublicChatClaudeStreamer.contexto(PublicChatPromptBuilder.Contacto.NINGUNO, "hola");
    }

    private static String delta(String texto) throws Exception {
        return "data: " + new ObjectMapper().writeValueAsString(Map.of(
            "type", "content_block_delta", "index", 0,
            "delta", Map.of("type", "text_delta", "text", texto)));
    }

    /** Une el texto de todos los eventos "delta" enviados por SSE. */
    private String textoEnviado(SseEmitter emitter) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        StringBuilder sb = new StringBuilder();
        for (String crudo : eventos(emitter)) {
            if (!crudo.contains("event:delta")) continue;
            int i = crudo.indexOf("{");
            sb.append(mapper.readTree(crudo.substring(i, crudo.lastIndexOf('}') + 1)).path("text").asText());
        }
        return sb.toString();
    }

    private List<String> eventos(SseEmitter emitter) throws Exception {
        ArgumentCaptor<SseEmitter.SseEventBuilder> captor = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
        verify(emitter, atLeastOnce()).send(captor.capture());
        return captor.getAllValues().stream()
            .map(ev -> ev.build().stream().map(d -> String.valueOf(d.getData())).collect(Collectors.joining()))
            .collect(Collectors.toList());
    }
}
