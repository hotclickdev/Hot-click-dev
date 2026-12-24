package com.hotclick.service.copilot;

/**
 * Recorte de la respuesta del copilot (panel y Telegram).
 */
public final class AiCopilotTextoRespuesta {

    public static final String VACIA = "No pude generar una respuesta. Probá reformular la pregunta.";
    public static final int MAX_CHARS = 8_000;
    /** Aviso corto cuando la IA se quedó sin espacio para terminar (stop_reason = max_tokens). */
    public static final String AVISO_CORTADA =
        "\n\n(Mi respuesta se cortó por el largo. Pedime que siga o hacé la pregunta más puntual.)";

    private AiCopilotTextoRespuesta() {}

    public static String normalizar(String texto, int maxChars) {
        if (texto == null || texto.isBlank()) return VACIA;
        if (texto.length() <= maxChars) return texto;
        // Si ya trae el aviso de corte, el recorte no lo puede comer.
        if (texto.endsWith(AVISO_CORTADA) && maxChars > AVISO_CORTADA.length()) {
            return texto.substring(0, maxChars - AVISO_CORTADA.length()) + AVISO_CORTADA;
        }
        return texto.substring(0, maxChars);
    }
}
