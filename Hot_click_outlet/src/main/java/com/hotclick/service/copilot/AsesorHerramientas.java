package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.dto.AccionPropuestaTelegram;
import com.hotclick.security.CapacidadesEquipo.Capacidad;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lista permitida de herramientas del Asesor (capa 3 del límite de tema) y capacidad que exige cada una.
 * Es una lista CERRADA: lo que no está aquí no se ofrece al modelo y, si el modelo lo pide igual, no se ejecuta.
 * En la Fase 0 no hay ninguna herramienta que escriba: los {@code proponer_*} del copiloto no están en la lista.
 */
@Component
class AsesorHerramientas {

    static final String ABRIR_PANTALLA = "abrir_pantalla";
    static final String REVISAR_CONFIGURACION = "revisar_configuracion";
    static final String NO_DISPONIBLE = "Esa herramienta no está disponible para tu rol. Decile al usuario que con su rol no puede hacer esto y que se lo pida al dueño.";

    /** Herramienta de consulta del copiloto → capacidad que la habilita (mismas que el panel). */
    private static final Map<String, String> CAPACIDAD_CONSULTA = Map.ofEntries(
        Map.entry("consultar_inventario", Capacidad.STOCK.id()),
        Map.entry("consultar_ventas", Capacidad.PEDIDOS.id()),
        Map.entry("recomendaciones", Capacidad.PRODUCTOS.id()),
        Map.entry("comparar_catalogo_publico", Capacidad.PRODUCTOS.id()),
        Map.entry("perfil_marca", Capacidad.PRODUCTOS.id()),
        Map.entry("consultar_clientes", Capacidad.CLIENTES.id()),
        Map.entry("reporte_negocio", Capacidad.PANEL.id()),
        Map.entry("proyeccion_negocio", Capacidad.PANEL.id()),
        Map.entry("consultar_finanzas", Capacidad.REPORTES_COSTOS.id()));

    private static final Map<String, String> PASOS = Map.ofEntries(
        Map.entry("consultar_inventario", "Revisando tu inventario…"),
        Map.entry("consultar_ventas", "Revisando tus ventas y pedidos…"),
        Map.entry("recomendaciones", "Buscando recomendaciones para tu negocio…"),
        Map.entry("comparar_catalogo_publico", "Comparando precios con el catálogo de HotClick…"),
        Map.entry("perfil_marca", "Revisando la ficha de tu tienda…"),
        Map.entry("consultar_clientes", "Revisando tus clientes…"),
        Map.entry("reporte_negocio", "Armando el reporte…"),
        Map.entry("proyeccion_negocio", "Calculando la proyección…"),
        Map.entry("consultar_finanzas", "Revisando tus finanzas…"),
        Map.entry(REVISAR_CONFIGURACION, "Revisando qué falta configurar…"),
        Map.entry(ABRIR_PANTALLA, "Preparando el botón…"));

    @Autowired private AiCopilotToolDefinitions toolDefinitions;
    @Autowired private AiCopilotToolExecutor toolExecutor;
    @Autowired private AsesorConfigRevision configRevision;

    /** Herramientas que este acceso puede usar, con su esquema para el modelo. */
    List<Map<String, Object>> tools(AsesorAcceso acceso) {
        List<Map<String, Object>> out = new ArrayList<>();
        // puedeGestionar=false: el Asesor de la Fase 0 nunca ofrece proponer_*.
        for (Map<String, Object> def : toolDefinitions.buildTools(acceso.empresaId(), false, acceso.esDueno())) {
            if (permitida(String.valueOf(def.get("name")), acceso)) out.add(def);
        }
        if (permitida(REVISAR_CONFIGURACION, acceso)) {
            out.add(toolDefinitions.toolDef(REVISAR_CONFIGURACION,
                "Revisa SOLO LECTURA qué falta configurar para vender: método de cobro, bodega, datos fiscales y ficha de productos. "
                    + "Usala cuando pregunten qué les falta para empezar a vender o por la factura electrónica.",
                Map.of("type", "object", "properties", Map.of())));
        }
        List<String> claves = AsesorPantallas.clavesPara(acceso);
        if (!claves.isEmpty()) {
            out.add(toolDefinitions.toolDef(ABRIR_PANTALLA,
                "Muestra al usuario un botón que abre una pantalla del panel (no cambia ningún dato). Usala para guiar: "
                    + "después de explicar un paso, ofrecé el botón de la pantalla donde se hace.",
                Map.of("type", "object",
                    "properties", Map.of(
                        "pantalla", Map.of("type", "string", "enum", claves, "description", "Pantalla a abrir"),
                        "filtro", Map.of("type", "string", "description",
                            "Filtro opcional: pedidos (pendientes, sin_atender, por_entregar) o productos (agotandose, sin_foto, sin_venta)")),
                    "required", List.of("pantalla"))));
        }
        return out;
    }

    boolean permitida(String herramienta, AsesorAcceso acceso) {
        if (herramienta == null) return false;
        if (ABRIR_PANTALLA.equals(herramienta)) return !AsesorPantallas.clavesPara(acceso).isEmpty();
        if (REVISAR_CONFIGURACION.equals(herramienta)) return acceso.puede(Capacidad.FISCAL.id());
        String capacidad = CAPACIDAD_CONSULTA.get(herramienta);
        return capacidad != null && acceso.puede(capacidad);
    }

    /** Texto «Revisando tu inventario…» del evento de paso (SSE). */
    String paso(String herramienta) {
        return PASOS.getOrDefault(herramienta, "Revisando tu negocio…");
    }

    /**
     * Ejecuta la herramienta pedida por el modelo. Revalida la lista permitida (el modelo puede pedir una que no se
     * le ofreció); el negocio sale siempre de {@code acceso}, nunca de los argumentos del modelo.
     */
    String ejecutar(AsesorAcceso acceso, String herramienta, JsonNode args, AsesorEjecucion ejecucion) {
        if (!permitida(herramienta, acceso)) return NO_DISPONIBLE;
        if (ABRIR_PANTALLA.equals(herramienta)) return abrirPantalla(acceso, args, ejecucion);
        if (REVISAR_CONFIGURACION.equals(herramienta)) return configRevision.revisar(acceso.empresaId());
        return toolExecutor.ejecutarTool(acceso.empresaId(), herramienta, args, new AccionPropuestaTelegram[1], acceso.esDueno());
    }

    private String abrirPantalla(AsesorAcceso acceso, JsonNode args, AsesorEjecucion ejecucion) {
        String clave = args == null ? null : args.path("pantalla").asText(null);
        AsesorPantallas.Pantalla p = AsesorPantallas.permitida(clave, acceso);
        if (p == null) return "Esa pantalla no existe o no está disponible para este rol. No ofrezcas ese botón.";
        String filtro = args.path("filtro").asText(null);
        if (filtro != null && !p.filtros().contains(filtro)) filtro = null;
        ejecucion.botonAbrirPantalla(p, filtro);
        return "Botón «Abrir " + p.etiqueta() + "» listo para el usuario.";
    }
}
