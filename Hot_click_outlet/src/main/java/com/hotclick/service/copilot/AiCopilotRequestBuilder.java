package com.hotclick.service.copilot;

import com.hotclick.model.AiMensaje;
import com.hotclick.repository.AiMensajeRepository;
import com.hotclick.utils.Constants;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
public class AiCopilotRequestBuilder {

    private static final Logger log = LoggerFactory.getLogger(AiCopilotRequestBuilder.class);
    private static final int HISTORY_TURNS = 8; // last N messages sent as context — bounds input tokens

    /**
     * Corte de privacidad (hora de Costa Rica): el momento en que arrancó esta versión del servidor. Los mensajes
     * guardados antes pueden haber nacido cuando las respuestas del Copiloto llevaban nombre, correo y teléfono del
     * comprador, así que no se reenvían al proveedor de IA. Al ser el arranque no hay fecha que acertar: cubre
     * cualquier día de despliegue y también una vuelta atrás. El costo es que tras un reinicio el Copiloto no
     * recuerda la charla anterior (la pantalla del negocio la sigue mostrando).
     */
    static final LocalDateTime HISTORIAL_ENVIABLE_DESDE = LocalDateTime.now(Constants.ZONA_CR);

    @Autowired private AiMensajeRepository aiMensajeRepository;

    /** Fija el corte al levantar la aplicación y no en la primera pregunta (que para entonces ya estaría guardada). */
    @PostConstruct
    void fijarCorte() {
        log.info("Copiloto: el historial anterior a {} no se reenvía al proveedor de IA", HISTORIAL_ENVIABLE_DESDE);
    }

    /**
     * Solo entran al prompt los mensajes del propio usuario (más los anteriores a V305 si es el dueño): el
     * historial de otro miembro puede traer respuestas financieras que este usuario no puede consultar.
     */
    public List<Map<String, Object>> buildMessages(Long empresaId, Long usuarioId, boolean esDueno, String userMessage) {
        // Los ÚLTIMOS N + 1 (el +1 cubre el mensaje del usuario que el caller ya guardó antes de llamar aquí).
        List<AiMensaje> recientes = usuarioId == null ? new ArrayList<>() : new ArrayList<>(aiMensajeRepository
            .recientesDelUsuario(empresaId, usuarioId, esDueno, PageRequest.of(0, HISTORY_TURNS + 1)));
        return construir(recientes, userMessage);
    }

    /**
     * @param recientes mensajes del más nuevo al más viejo (se modifica la lista)
     * @return historial cronológico (sin el mensaje recién guardado, que se agrega al final una sola vez);
     *         solo con mensajes de {@link #HISTORIAL_ENVIABLE_DESDE} en adelante
     */
    static List<Map<String, Object>> construir(List<AiMensaje> recientes, String userMessage) {
        // El caller guarda el mensaje del usuario ANTES de pedir el historial: sin esto iría duplicado.
        if (!recientes.isEmpty()) {
            AiMensaje ultimo = recientes.get(0);
            if ("user".equals(ultimo.getRol()) && userMessage != null && userMessage.equals(ultimo.getContenido())) {
                recientes.remove(0);
            }
        }
        // Privacidad: lo guardado antes del corte puede traer nombre, correo o teléfono de un comprador
        // (las respuestas de antes de los alias «Cliente N» los incluían) y no sale del negocio hacia el proveedor.
        recientes = new ArrayList<>(recientes.stream()
            .filter(m -> m.getFechaCreacion() != null && !m.getFechaCreacion().isBefore(HISTORIAL_ENVIABLE_DESDE))
            .toList());
        if (recientes.size() > HISTORY_TURNS) recientes = new ArrayList<>(recientes.subList(0, HISTORY_TURNS));
        Collections.reverse(recientes);
        // La API de Claude espera que la conversación abra con el usuario.
        while (!recientes.isEmpty() && !"user".equals(recientes.get(0).getRol())) recientes.remove(0);

        List<Map<String, Object>> history = new ArrayList<>();
        for (AiMensaje m : recientes) {
            String content = m.getContenido();
            history.add(Map.of("role", m.getRol(), "content", content != null ? content : ""));
        }
        history.add(Map.of("role", "user", "content", userMessage));
        return history;
    }
}
