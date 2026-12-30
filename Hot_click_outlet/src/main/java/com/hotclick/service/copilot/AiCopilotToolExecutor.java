package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.dto.AccionPropuestaTelegram;
import com.hotclick.model.Empresa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class AiCopilotToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(AiCopilotToolExecutor.class);

    @Autowired private AiCopilotContextBuilder contextBuilder;
    @Autowired private AiCopilotToolDefinitions toolDefinitions;
    @Autowired private AiCopilotMutationTools   mutationTools;
    @Autowired private com.hotclick.security.VisibilidadEmpleado visibilidadEmpleado;

    /** Herramientas que responden existencias (o las cambian): fuera para quien no puede verlas. */
    private static final java.util.Set<String> TOOLS_DE_EXISTENCIAS = java.util.Set.of(
        "consultar_inventario", "recomendaciones", "proyeccion_negocio", "proponer_ajustar_stock");

    private boolean ocultaExistencias(Long empresaId, boolean esDueno) {
        return !esDueno && visibilidadEmpleado.ocultosPara(empresaId, false)
            .contains(com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS);
    }

    // ── Tool-calling (Telegram y panel admin) ────────────────────────────────
    // El panel usa las mismas tools de consulta; las de mutación (proponer_*)
    // solo se exponen en Telegram con confirmación por botón.

    public String buildSystemPromptConTools(Long empresaId, Empresa empresa, String nombreUsuario,
                                          boolean puedeGestionar, boolean esDueno) {
        return toolDefinitions.buildSystemPromptConTools(empresaId, empresa, nombreUsuario, puedeGestionar, esDueno);
    }

    public List<Map<String, Object>> buildTools(Long empresaId, boolean puedeGestionar, boolean esDueno) {
        List<Map<String, Object>> tools = toolDefinitions.buildTools(empresaId, puedeGestionar, esDueno);
        if (!ocultaExistencias(empresaId, esDueno)) return tools;
        return tools.stream().filter(t -> !TOOLS_DE_EXISTENCIAS.contains(String.valueOf(t.get("name")))).toList();
    }

    /** Verifica el feature "reportes" sin depender del TenantContext ambiente — el webhook de Telegram es público y no lo setea. */
    boolean tieneFeatureReportes(Long empresaId) {
        return toolDefinitions.tieneFeatureReportes(empresaId);
    }

    /** Formato de tool de la Messages API de Claude — plano, sin la envoltura {type:"function", function:{...}} de OpenAI. */
    Map<String, Object> toolDef(String name, String description, Map<String, Object> parameters) {
        return toolDefinitions.toolDef(name, description, parameters);
    }

    public String ejecutarTool(Long empresaId, String nombre, JsonNode args, AccionPropuestaTelegram[] accionHolder,
                               boolean esDueno) {
        if ("consultar_finanzas".equals(nombre) && !esDueno) {
            return "Las finanzas del negocio solo las puede consultar el dueño.";
        }
        boolean sinExistencias = ocultaExistencias(empresaId, esDueno);
        if (sinExistencias && TOOLS_DE_EXISTENCIAS.contains(nombre)) {
            return "El dueño del negocio no permite que el equipo vea las existencias.";
        }
        try {
            return switch (nombre) {
                case "consultar_inventario" -> contextBuilder.getInventarioData(empresaId);
                case "consultar_ventas"     -> sinExistencias
                    ? contextBuilder.getVentasDataSinExistencias(empresaId) : contextBuilder.getVentasData(empresaId);
                case "recomendaciones"      -> contextBuilder.getRecomendacionesData(empresaId);
                case "consultar_clientes"   -> contextBuilder.getClientesData(empresaId);
                case "consultar_finanzas"   -> contextBuilder.getFinanzasData(empresaId, args);
                case "reporte_negocio"      -> sinExistencias
                    ? contextBuilder.getReporteNegocioSinExistencias(empresaId, args)
                    : contextBuilder.getReporteNegocio(empresaId, args);
                case "comparar_catalogo_publico" -> contextBuilder.compararCatalogoPublico(empresaId);
                case "proyeccion_negocio"   -> contextBuilder.getProyeccion(empresaId);
                case "perfil_marca"         -> contextBuilder.getPerfilMarca(empresaId);
                case "proponer_cambiar_estado_pedido" -> mutationTools.proponerCambiarEstadoPedido(empresaId, args, accionHolder);
                case "proponer_asignar_guia"          -> mutationTools.proponerAsignarGuia(empresaId, args, accionHolder);
                case "proponer_ajustar_stock"         -> mutationTools.proponerAjustarStock(empresaId, args, accionHolder);
                case "proponer_aplicar_oferta"        -> mutationTools.proponerAplicarOferta(empresaId, args, accionHolder);
                default -> "Herramienta desconocida: " + nombre;
            };
        } catch (DataAccessException e) {
            log.warn("[AI-tool] empresaId={} tool={} datos no disponibles: {}", empresaId, nombre, e.getMessage());
            return "No se pudo obtener el dato en este momento.";
        }
    }
}
