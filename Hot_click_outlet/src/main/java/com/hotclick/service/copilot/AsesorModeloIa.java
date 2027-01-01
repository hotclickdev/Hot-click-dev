package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Lo único que el Asesor necesita del modelo. Una implementación real ({@link AsesorModeloClaude}) y una simulada
 * en las pruebas: ninguna prueba llama a la API real.
 */
public interface AsesorModeloIa {

    /** Ejecuta una herramienta pedida por el modelo y devuelve el texto del resultado. */
    @FunctionalInterface
    interface Ejecutor {
        String ejecutar(String herramienta, JsonNode argumentos);
    }

    boolean disponible();

    /** «DENTRO» o «FUERA» (una palabra); null si el modelo no respondió. */
    String clasificar(Long empresaId, String mensaje);

    /** Conversación con herramientas. null si el proveedor falló (el caller devuelve la consulta). */
    AiCopilotClaudeClient.ResultadoLoopClaude conversar(Long empresaId, String systemPrompt,
            List<Map<String, Object>> mensajes, List<Map<String, Object>> herramientas, Ejecutor ejecutor)
            throws IOException, InterruptedException;
}
