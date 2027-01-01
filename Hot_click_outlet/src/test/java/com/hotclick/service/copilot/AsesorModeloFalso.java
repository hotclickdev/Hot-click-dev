package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Modelo simulado: nunca llama a la API real. El «clasificador» decide por una palabra clave de prueba. */
class AsesorModeloFalso implements AsesorModeloIa {
    static final ObjectMapper JSON = new ObjectMapper();

    int clasificaciones;
    int conversaciones;
    String respuesta = "Tenés 3 productos bajo el mínimo.";
    String herramientaAPedir;      // si no es null, la «pide» el modelo antes de responder
    String argumentos = "{}";
    final List<String> resultadosDeHerramientas = new ArrayList<>();
    String ultimoSistema;
    List<Map<String, Object>> ultimasHerramientas;
    Function<String, String> clasificador = m -> m.toLowerCase().contains("hotclick") ? "DENTRO" : "FUERA";

    @Override public boolean disponible() { return true; }

    @Override public String clasificar(Long empresaId, String mensaje) {
        clasificaciones++;
        return clasificador.apply(mensaje);
    }

    @Override
    public AiCopilotClaudeClient.ResultadoLoopClaude conversar(Long empresaId, String sistema,
            List<Map<String, Object>> mensajes, List<Map<String, Object>> herramientas, Ejecutor ejecutor) throws java.io.IOException {
        conversaciones++;
        ultimoSistema = sistema;
        ultimasHerramientas = herramientas;
        if (herramientaAPedir != null) {
            JsonNode args = JSON.readTree(argumentos);
            resultadosDeHerramientas.add(ejecutor.ejecutar(herramientaAPedir, args));
        }
        if (respuesta == null) return null; // el proveedor falló
        return new AiCopilotClaudeClient.ResultadoLoopClaude(respuesta, 100, 20, null);
    }
}
