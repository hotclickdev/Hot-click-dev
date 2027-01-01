package com.hotclick.service.copilot;

import com.hotclick.model.AiMensaje;
import com.hotclick.repository.AiMensajeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Privacidad: el historial guardado antes de {@link AiCopilotRequestBuilder#HISTORIAL_ENVIABLE_DESDE} nació cuando
 * las respuestas del Copiloto llevaban nombre, correo y teléfono del comprador. Esos mensajes no salen del negocio:
 * no se reenvían al proveedor de IA (la pantalla del dueño sí los sigue mostrando).
 */
@DisplayName("Copiloto: el historial anterior al corte de privacidad no se reenvía al proveedor")
class AiCopilotHistorialPrivacidadTest {

    private static final LocalDateTime CORTE = AiCopilotRequestBuilder.HISTORIAL_ENVIABLE_DESDE;

    private static AiMensaje msg(String rol, String texto, LocalDateTime fecha) {
        AiMensaje m = new AiMensaje();
        m.setRol(rol);
        m.setContenido(texto);
        ReflectionTestUtils.setField(m, "fechaCreacion", fecha);
        return m;
    }

    @Test
    @DisplayName("Una charla de antes del corte (con nombre, correo y teléfono) no viaja: solo va la pregunta nueva")
    void charlaViejaConDatosNoSeReenvia() {
        List<AiMensaje> antes = new ArrayList<>(List.of(
            msg("assistant", "Ana López (ana.lopez@example.com, 8888-1234) debe ₡5.000", CORTE.minusDays(2)),
            msg("user", "¿Cuánto debe Ana López?", CORTE.minusDays(2).minusMinutes(1))));

        List<Map<String, Object>> enviados = AiCopilotRequestBuilder.construir(antes, "¿cuál despacho primero?");

        assertThat(enviados).extracting(m -> m.get("content")).containsExactly("¿cuál despacho primero?");
        assertThat(enviados.toString()).doesNotContain("Ana", "ana.lopez", "8888-1234", "₡5.000");
    }

    @Test
    @DisplayName("Desde el corte (inclusive) el historial reciente sí se reenvía, en orden y sin los viejos")
    void desdeElCorteSiSeReenvia() {
        List<AiMensaje> nuevosYViejos = new ArrayList<>(List.of(
            msg("assistant", "Tenés 3 pedidos pendientes: Cliente 2 y Cliente 3", CORTE.plusMinutes(4)),
            msg("user", "¿y los pedidos pendientes?", CORTE),
            msg("assistant", "Ana López debe ₡5.000", CORTE.minusNanos(1)),
            msg("user", "¿Cuánto debe Ana López?", CORTE.minusMinutes(1))));

        List<Map<String, Object>> enviados = AiCopilotRequestBuilder.construir(nuevosYViejos, "¿cuál despacho primero?");

        assertThat(enviados).extracting(m -> m.get("content")).containsExactly(
            "¿y los pedidos pendientes?", "Tenés 3 pedidos pendientes: Cliente 2 y Cliente 3", "¿cuál despacho primero?");
    }

    @Test
    @DisplayName("Un mensaje sin fecha de creación no se reenvía: no hay prueba de que nació después del corte")
    void sinFechaNoSeReenvia() {
        List<AiMensaje> sinFecha = new ArrayList<>(List.of(msg("user", "¿Cuánto debe Ana López?", null)));

        List<Map<String, Object>> enviados = AiCopilotRequestBuilder.construir(sinFecha, "¿algo nuevo?");

        assertThat(enviados).extracting(m -> m.get("content")).containsExactly("¿algo nuevo?");
    }

    @Test
    @DisplayName("La pantalla del negocio sigue mostrando la charla vieja: el corte es solo para el envío al proveedor")
    void pantallaSigueMostrandoElViejo() {
        AiMensajeRepository repo = mock(AiMensajeRepository.class);
        AiMensaje viejo = msg("assistant", "Ana López debe ₡5.000", CORTE.minusDays(1));
        ReflectionTestUtils.setField(viejo, "id", 7L);
        when(repo.recientesDelUsuario(5L, 9L, false, PageRequest.of(0, 50))).thenReturn(new ArrayList<>(List.of(viejo)));
        AiCopilotHistoryService pantalla = new AiCopilotHistoryService();
        ReflectionTestUtils.setField(pantalla, "aiMensajeRepository", repo);

        List<Map<String, Object>> historial = pantalla.getHistorial(5L, 9L, false);

        assertThat(historial).extracting(m -> m.get("contenido")).containsExactly("Ana López debe ₡5.000");
    }
}
