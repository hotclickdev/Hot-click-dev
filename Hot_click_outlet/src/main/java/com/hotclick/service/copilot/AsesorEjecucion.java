package com.hotclick.service.copilot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lo que las herramientas dejan para el cliente durante una consulta (botones que abren pantallas). */
final class AsesorEjecucion {

    private final List<Map<String, Object>> botones = new ArrayList<>();

    void botonAbrirPantalla(AsesorPantallas.Pantalla p, String filtro) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("tipo", "abrir_pantalla");
        b.put("pantalla", p.clave());
        b.put("etiqueta", "Abrir " + p.etiqueta());
        if (filtro != null) b.put("filtro", filtro);
        botones.add(b);
    }

    List<Map<String, Object>> botones() {
        return botones;
    }
}
