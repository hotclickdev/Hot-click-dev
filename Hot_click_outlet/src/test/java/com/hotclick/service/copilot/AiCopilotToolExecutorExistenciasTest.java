package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.security.VisibilidadEmpleado;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Copilot: con existencias ocultas, el equipo no las consulta por chat")
class AiCopilotToolExecutorExistenciasTest {

    private final AiCopilotContextBuilder contexto = mock(AiCopilotContextBuilder.class);
    private final AiCopilotToolDefinitions definiciones = mock(AiCopilotToolDefinitions.class);
    private final VisibilidadEmpleado visibilidad = mock(VisibilidadEmpleado.class);
    private final AiCopilotToolExecutor executor = new AiCopilotToolExecutor();

    AiCopilotToolExecutorExistenciasTest() {
        ReflectionTestUtils.setField(executor, "contextBuilder", contexto);
        ReflectionTestUtils.setField(executor, "toolDefinitions", definiciones);
        ReflectionTestUtils.setField(executor, "visibilidadEmpleado", visibilidad);
        when(visibilidad.ocultosPara(1L, false)).thenReturn(Set.of(VisibilidadEmpleado.Dato.EXISTENCIAS));
    }

    @Test
    @DisplayName("las herramientas de existencias no se ofrecen ni se ejecutan")
    void sinHerramientasDeExistencias() throws Exception {
        List<Map<String, Object>> todas = List.of(
            Map.of("name", "consultar_inventario"), Map.of("name", "proponer_ajustar_stock"),
            Map.of("name", "consultar_ventas"));
        when(definiciones.buildTools(1L, true, false)).thenReturn(todas);

        assertThat(executor.buildTools(1L, true, false)).extracting(t -> t.get("name"))
            .containsExactly("consultar_ventas");
        assertThat(executor.ejecutarTool(1L, "consultar_inventario", new ObjectMapper().readTree("{}"), null, false))
            .contains("no permite");
        verify(contexto, never()).getInventarioData(1L);
    }

    @Test
    @DisplayName("ventas y reporte salen sin la parte de existencias")
    void ventasSinExistencias() throws Exception {
        var args = new ObjectMapper().readTree("{}");
        when(contexto.getVentasDataSinExistencias(1L)).thenReturn("VENTAS");
        when(contexto.getReporteNegocioSinExistencias(1L, args)).thenReturn("REPORTE");

        assertThat(executor.ejecutarTool(1L, "consultar_ventas", args, null, false)).isEqualTo("VENTAS");
        assertThat(executor.ejecutarTool(1L, "reporte_negocio", args, null, false)).isEqualTo("REPORTE");
    }
}
