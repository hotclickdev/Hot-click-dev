package com.hotclick.service.copilot;

import com.hotclick.model.AiMensaje;
import com.hotclick.repository.AiMensajeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Historial del Copilot (hot_click_ai_mensaje_tb).
 * Extraído bit-idéntico de AiCopilotService — no cambia comportamiento.
 */
@Service
public class AiCopilotHistoryService {

    @Autowired private AiMensajeRepository aiMensajeRepository;

    /**
     * Los últimos 50 mensajes del USUARIO en el negocio (el historial es personal: un empleado no ve lo que el
     * dueño preguntó). Sin usuario identificado no se devuelve nada. Los mensajes anteriores a V305 no tienen
     * autor y solo los ve el dueño.
     */
    public List<Map<String, Object>> getHistorial(Long empresaId, Long usuarioId, boolean esDueno) {
        if (empresaId == null || usuarioId == null) return List.of();
        // Los 50 MÁS RECIENTES, mostrados en orden cronológico.
        List<AiMensaje> recientes = new ArrayList<>(aiMensajeRepository
            .recientesDelUsuario(empresaId, usuarioId, esDueno, PageRequest.of(0, 50)));
        Collections.reverse(recientes);
        return recientes
            .stream().map(m -> Map.<String, Object>of(
                "id",       m.getId(),
                "rol",      m.getRol(),
                "contenido", m.getContenido(),
                "fecha",    m.getFechaCreacion() != null ? m.getFechaCreacion().toString() : ""
            )).collect(java.util.stream.Collectors.toList());
    }

    @Transactional
    public void limpiarHistorial(Long empresaId, Long usuarioId, boolean esDueno) {
        if (empresaId == null || usuarioId == null) return;
        aiMensajeRepository.borrarDelUsuario(empresaId, usuarioId, esDueno);
    }
}
