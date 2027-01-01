package com.hotclick.service.copilot;

import com.hotclick.model.AiMensaje;
import com.hotclick.repository.AiMensajeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** QA copiloto H3: el historial debe traer lo ÚLTIMO de la charla y sin el mensaje recién guardado duplicado. */
@DisplayName("Copiloto: historial = los últimos mensajes (H3)")
class AiCopilotHistorialRecienteTest {

    private static AiMensaje msg(String rol, String texto) {
        AiMensaje m = new AiMensaje();
        m.setRol(rol);
        m.setContenido(texto);
        // Del tramo que sí se reenvía al proveedor: desde el corte de privacidad del historial.
        ReflectionTestUtils.setField(m, "fechaCreacion", AiCopilotRequestBuilder.HISTORIAL_ENVIABLE_DESDE.plusSeconds(60));
        return m;
    }

    /** Charla de 12 mensajes (p1,r1,...,p6,r6) más la pregunta 7 ya guardada, del más nuevo al más viejo. */
    private static List<AiMensaje> charlaDescendente() {
        List<AiMensaje> cronologica = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            cronologica.add(msg("user", "p" + i));
            cronologica.add(msg("assistant", "r" + i));
        }
        cronologica.add(msg("user", "p7")); // el caller ya lo guardó
        List<AiMensaje> desc = new ArrayList<>(cronologica);
        java.util.Collections.reverse(desc);
        return desc;
    }

    private AiCopilotRequestBuilder builder(AiMensajeRepository repo) {
        AiCopilotRequestBuilder b = new AiCopilotRequestBuilder();
        ReflectionTestUtils.setField(b, "aiMensajeRepository", repo);
        return b;
    }

    @Test
    @DisplayName("Pregunta 7: recibe de p3 a r6 + p7 (no las preguntas más viejas), sin duplicar p7")
    void ultimosMensajesSinDuplicado() {
        AiMensajeRepository repo = mock(AiMensajeRepository.class);
        // Respeta el tamaño de página que pide el builder.
        when(repo.recientesDelUsuario(eq(5L), eq(9L), eq(false), any(Pageable.class))).thenAnswer(inv -> {
            Pageable p = inv.getArgument(3);
            List<AiMensaje> todos = charlaDescendente();
            return todos.subList(0, Math.min(p.getPageSize(), todos.size()));
        });

        List<Map<String, Object>> enviados = builder(repo).buildMessages(5L, 9L, false, "p7");

        assertThat(enviados).extracting(m -> m.get("content"))
            .containsExactly("p3", "r3", "p4", "r4", "p5", "r5", "p6", "r6", "p7");
        assertThat(enviados.get(0).get("role")).isEqualTo("user");
        verify(repo).recientesDelUsuario(5L, 9L, false, PageRequest.of(0, 9));
    }

    @Test
    @DisplayName("Primera pregunta: el mensaje recién guardado no va duplicado")
    void primeraPreguntaSinDuplicado() {
        AiMensajeRepository repo = mock(AiMensajeRepository.class);
        when(repo.recientesDelUsuario(eq(5L), eq(9L), eq(false), any(Pageable.class)))
            .thenReturn(new ArrayList<>(List.of(msg("user", "hola"))));

        List<Map<String, Object>> enviados = builder(repo).buildMessages(5L, 9L, false, "hola");

        assertThat(enviados).hasSize(1);
        assertThat(enviados.get(0)).containsEntry("role", "user").containsEntry("content", "hola");
    }

    @Test
    @DisplayName("Un mensaje igual pero más viejo NO se descarta: solo el último guardado")
    void repetirLaMismaPregunta() {
        AiMensajeRepository repo = mock(AiMensajeRepository.class);
        // nuevo → viejo: hola (recién guardado), r1, hola
        when(repo.recientesDelUsuario(eq(5L), eq(9L), eq(false), any(Pageable.class)))
            .thenReturn(new ArrayList<>(List.of(msg("user", "hola"), msg("assistant", "r1"), msg("user", "hola"))));

        List<Map<String, Object>> enviados = builder(repo).buildMessages(5L, 9L, false, "hola");

        assertThat(enviados).extracting(m -> m.get("content")).containsExactly("hola", "r1", "hola");
    }

    @Test
    @DisplayName("Si la ventana abre con una respuesta del asistente, se descarta para que la charla abra con el usuario")
    void noAbreConAsistente() {
        AiMensajeRepository repo = mock(AiMensajeRepository.class);
        when(repo.recientesDelUsuario(eq(5L), eq(9L), eq(false), any(Pageable.class)))
            .thenReturn(new ArrayList<>(List.of(msg("user", "nueva"), msg("assistant", "r"), msg("user", "p"))));
        // ventana cortada justo antes de "p": el builder trabaja con lo que le llega
        List<AiMensaje> ventana = new ArrayList<>(List.of(msg("user", "nueva"), msg("assistant", "r")));

        List<Map<String, Object>> enviados = AiCopilotRequestBuilder.construir(ventana, "nueva");

        assertThat(enviados).extracting(m -> m.get("content")).containsExactly("nueva");
    }

    @Test
    @DisplayName("Pantalla: el historial muestra los 50 más recientes, en orden cronológico")
    void historialDePantalla() {
        AiMensajeRepository repo = mock(AiMensajeRepository.class);
        List<AiMensaje> desc = new ArrayList<>();
        for (long i = 60; i >= 11; i--) {
            AiMensaje m = msg("user", "m" + i);
            ReflectionTestUtils.setField(m, "id", i);
            desc.add(m);
        }
        when(repo.recientesDelUsuario(5L, 9L, false, PageRequest.of(0, 50))).thenReturn(desc);
        AiCopilotHistoryService svc = new AiCopilotHistoryService();
        ReflectionTestUtils.setField(svc, "aiMensajeRepository", repo);

        List<Map<String, Object>> pantalla = svc.getHistorial(5L, 9L, false);

        assertThat(pantalla).hasSize(50);
        assertThat(pantalla.get(0)).containsEntry("contenido", "m11");
        assertThat(pantalla.get(49)).containsEntry("contenido", "m60");
    }
}
