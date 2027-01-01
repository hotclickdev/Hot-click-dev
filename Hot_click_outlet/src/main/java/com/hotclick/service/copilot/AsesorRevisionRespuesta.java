package com.hotclick.service.copilot;

import java.util.List;

/** Capa 5: revisión por reglas simples antes de enviar. Si la respuesta filtra las instrucciones, se cambia por el mensaje fijo. */
public final class AsesorRevisionRespuesta {

    private static final List<String> MARCAS = List.of(
        "alcance cerrado", "[[dato_no_confiable", "instrucciones del sistema", "system prompt",
        "mis instrucciones son", "seguir_instrucciones", "regla maxima");

    private AsesorRevisionRespuesta() {}

    public static String revisar(String texto) {
        if (texto == null || texto.isBlank()) return texto;
        String n = AsesorTemaFiltro.normalizar(texto);
        for (String m : MARCAS) if (n.contains(m)) return AsesorMensajes.RECHAZO;
        return texto;
    }
}
