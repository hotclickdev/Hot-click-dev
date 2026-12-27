package com.hotclick.service.copilot;

import com.hotclick.service.AiQuotaService;
import com.hotclick.service.AiQuotaService.ResultadoReserva;
import com.hotclick.service.ReservaConsultaIa;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Venta cruzada: gasta cupo cuando el plan tiene consultas y nunca manda el nombre del comprador. Claude simulado. */
class AiCopilotCrossSellCupoTest {

    private final AiCopilotCrossSellContextLoader loader = mock(AiCopilotCrossSellContextLoader.class);
    private final AiCopilotCrossSellClaudeCaller claude = mock(AiCopilotCrossSellClaudeCaller.class);
    private final AiQuotaService cuota = mock(AiQuotaService.class);
    private final AiCopilotCrossSellService servicio = new AiCopilotCrossSellService();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "claudeApiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(servicio, "contextLoader", loader);
        ReflectionTestUtils.setField(servicio, "claudeCaller", claude);
        ReflectionTestUtils.setField(servicio, "aiQuotaService", cuota);
        when(loader.cargar(7L, 3L)).thenReturn(new AiCopilotCrossSellContextLoader.CrossSellContext(
            List.of("Silla"), List.of(Map.of("nombre_producto", "Mesa", "precio_venta", 1000))));
        when(loader.armarDatosPrompt(any())).thenReturn("datos");
    }

    @ParameterizedTest
    @EnumSource(value = ResultadoReserva.class, names = {"CUOTA_MENSUAL_AGOTADA", "TOPE_DIARIO"})
    void conElCupoAgotadoNoLlamaAlModelo(ResultadoReserva agotado) {
        when(cuota.reservar(7L)).thenReturn(agotado);
        assertThat(servicio.crossSellCliente(7L, 3L)).isNull();
        verifyNoInteractions(claude);
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    void planConCeroConsultasSigueConSugerenciaYSinGastarCupo() {
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.SIN_PLAN);
        when(claude.solicitarSugerencia(eq(7L), eq(3L), anyString(), any())).thenReturn("¡Hola!");
        assertThat(servicio.crossSellCliente(7L, 3L)).isEqualTo("¡Hola!");
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    void planConCeroConsultasSiElProveedorFallaNoDevuelveLoQueNoReservo() {
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.SIN_PLAN);
        assertThat(servicio.crossSellCliente(7L, 3L)).isNull();
        verify(claude).solicitarSugerencia(eq(7L), eq(3L), anyString(), any());
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    void conRespuestaLaConsultaQuedaGastada() {
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.OK);
        when(claude.solicitarSugerencia(eq(7L), eq(3L), anyString(), any())).thenReturn("¡Hola!");
        assertThat(servicio.crossSellCliente(7L, 3L)).isEqualTo("¡Hola!");
        verify(cuota).reservar(7L);
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    void siElProveedorFallaSeDevuelve() {
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.OK);
        assertThat(servicio.crossSellCliente(7L, 3L)).isNull();
        verify(cuota).devolverConsulta(7L);
    }

    @Test
    void siContestoVacioNoSeDevuelvePorqueYaSePago() {
        when(cuota.reservar(7L)).thenReturn(ResultadoReserva.OK);
        when(claude.solicitarSugerencia(eq(7L), eq(3L), anyString(), any())).thenAnswer(i -> {
            i.<ReservaConsultaIa>getArgument(3).marcarEntregada();
            return null;
        });
        assertThat(servicio.crossSellCliente(7L, 3L)).isNull();
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    void sinHistorialNoGastaCupo() {
        when(loader.cargar(7L, 3L)).thenReturn(null);
        assertThat(servicio.crossSellCliente(7L, 3L)).isNull();
        verifyNoInteractions(cuota, claude);
    }

    @Test
    void elContextoNoConsultaNiLlevaElNombreDelComprador() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AiCopilotCrossSellContextLoader real = new AiCopilotCrossSellContextLoader();
        ReflectionTestUtils.setField(real, "jdbc", jdbc);
        when(jdbc.queryForList(anyString(), eq(String.class), any(), any())).thenReturn(List.of("Silla"));
        when(jdbc.queryForList(anyString(), any(Object.class), any(), any(), any(), any()))
            .thenReturn(List.of(Map.of("nombre_producto", "Mesa", "precio_venta", 1000)));

        String datos = real.armarDatosPrompt(real.cargar(7L, 3L));

        assertThat(datos).contains("no tenés su nombre").contains("Silla").contains("Mesa");
        assertThat(mockingDetails(jdbc).getInvocations())
            .noneMatch(i -> String.valueOf((Object) i.getArgument(0)).contains("hot_click_usuario_tb"));
    }
}
