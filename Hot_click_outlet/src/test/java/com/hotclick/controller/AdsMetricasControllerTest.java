package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.AdsGastoDiario;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.analytics.AdsMetricasService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DisplayName("AdsMetricas: validación de fechas, rangos y montos")
class AdsMetricasControllerTest {

    private static final LocalDate HOY = LocalDate.now(Constants.ZONA_CR);

    private CompanyScope scope;
    private AdsMetricasService service;
    private AdsMetricasController ctrl;

    @BeforeEach
    void setUp() {
        scope = mock(CompanyScope.class);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(5L);
        service = mock(AdsMetricasService.class);
        when(service.resumen(any(), any(), any(), anyInt())).thenReturn(Map.of());
        when(service.listarGastos(any(), any(), any())).thenReturn(List.of());
        when(service.upsertGasto(any(), any(), any(), any(), anyInt(), any(), any()))
            .thenReturn(new AdsGastoDiario());
        ctrl = new AdsMetricasController(service, scope);
    }

    private static ResponseDTO body(ResponseEntity<?> resp) {
        return (ResponseDTO) resp.getBody();
    }

    @Test
    @DisplayName("Metricas sin fechas usa el rango por defecto de 30 días")
    void metricasSinFechas() {
        ResponseEntity<?> resp = ctrl.metricas(null, null, 7);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(body(resp).isSuccess()).isTrue();
        ArgumentCaptor<LocalDate> desde = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> hasta = ArgumentCaptor.forClass(LocalDate.class);
        verify(service).resumen(eq(5L), desde.capture(), hasta.capture(), eq(7));
        assertThat(hasta.getValue()).isEqualTo(HOY);
        assertThat(desde.getValue()).isEqualTo(HOY.minusDays(29));
    }

    @Test
    @DisplayName("Fecha mal escrita responde 400 con el campo y el formato AAAA-MM-DD")
    void fechaInvalida() {
        ResponseEntity<?> resp = ctrl.metricas("28/12/2026", null, 7);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).isSuccess()).isFalse();
        assertThat(body(resp).getMessage()).contains("desde").contains("AAAA-MM-DD");
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Hasta mal escrita responde 400 mencionando el campo hasta")
    void hastaInvalida() {
        ResponseEntity<?> resp = ctrl.listarGastos(null, "2026-13-40");
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).getMessage()).contains("hasta").contains("AAAA-MM-DD");
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Rango invertido responde 400 en vez de métricas en cero")
    void rangoInvertido() {
        ResponseEntity<?> resp = ctrl.metricas(HOY.minusDays(1).toString(), HOY.minusDays(5).toString(), 7);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).isSuccess()).isFalse();
        assertThat(body(resp).getMessage()).contains("desde").contains("hasta");
        verify(service, never()).resumen(any(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("Rango de 366 días (máximo) se acepta")
    void rangoMaximoAceptado() {
        ResponseEntity<?> resp = ctrl.metricas(HOY.minusDays(366).toString(), HOY.toString(), 7);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(body(resp).isSuccess()).isTrue();
        verify(service).resumen(eq(5L), any(), any(), anyInt());
    }

    @Test
    @DisplayName("Rango de 367 días responde 400")
    void rangoExcedido() {
        ResponseEntity<?> resp = ctrl.metricas(HOY.minusDays(367).toString(), HOY.toString(), 7);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).getMessage()).contains("366");
        verify(service, never()).resumen(any(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("Gasto correcto se registra")
    void gastoCorrecto() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", HOY.minusDays(2).toString());
        body.put("campana", "Verano");
        body.put("canal", "meta");
        body.put("montoCrc", 5000);
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(body(resp).isSuccess()).isTrue();
        verify(service).upsertGasto(eq(5L), eq(HOY.minusDays(2)), eq("meta"), eq("Verano"), eq(5000), any(), eq("manual"));
    }

    @Test
    @DisplayName("Gasto con monto negativo responde 400 y no guarda")
    void gastoMontoNegativo() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", HOY.toString());
        body.put("campana", "Verano");
        body.put("montoCrc", -100);
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).getMessage()).contains("montoCrc");
        verify(service, never()).upsertGasto(any(), any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("montoCrc nulo responde 400 y no guarda")
    void gastoMontoNulo() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", HOY.toString());
        body.put("campana", "Verano");
        body.put("montoCrc", null);
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).getMessage()).contains("montoCrc");
        verify(service, never()).upsertGasto(any(), any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("montoCrc ausente conserva el 0 y se registra")
    void gastoMontoAusenteConservaCero() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", HOY.toString());
        body.put("campana", "Verano");
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        verify(service).upsertGasto(eq(5L), any(), any(), any(), eq(0), any(), any());
    }

    @Test
    @DisplayName("Fecha de gasto en el futuro responde 400 y no guarda")
    void gastoFechaFutura() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", HOY.plusDays(1).toString());
        body.put("campana", "Verano");
        body.put("montoCrc", 1000);
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).getMessage()).contains("futuro");
        verify(service, never()).upsertGasto(any(), any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Fecha de gasto mal escrita responde 400")
    void gastoFechaInvalida() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", "ayer");
        body.put("campana", "Verano");
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(body(resp).getMessage()).contains("fecha").contains("AAAA-MM-DD");
        verify(service, never()).upsertGasto(any(), any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Textos fuera del tope responde 400 y no guarda")
    void textosLargos() {
        Map<String, Object> canalLargo = new HashMap<>();
        canalLargo.put("fecha", HOY.toString());
        canalLargo.put("campana", "Verano");
        canalLargo.put("canal", "c".repeat(41));
        ResponseEntity<?> r1 = ctrl.crearGasto(canalLargo);
        assertThat(r1.getStatusCode().value()).isEqualTo(400);
        assertThat(body(r1).getMessage()).contains("canal");

        Map<String, Object> campanaLarga = new HashMap<>();
        campanaLarga.put("fecha", HOY.toString());
        campanaLarga.put("campana", "x".repeat(256));
        ResponseEntity<?> r2 = ctrl.crearGasto(campanaLarga);
        assertThat(r2.getStatusCode().value()).isEqualTo(400);
        assertThat(body(r2).getMessage()).contains("campana");

        Map<String, Object> notasLargas = new HashMap<>();
        notasLargas.put("fecha", HOY.toString());
        notasLargas.put("campana", "Verano");
        notasLargas.put("notas", "n".repeat(1001));
        ResponseEntity<?> r3 = ctrl.crearGasto(notasLargas);
        assertThat(r3.getStatusCode().value()).isEqualTo(400);
        assertThat(body(r3).getMessage()).contains("notas");

        verify(service, never()).upsertGasto(any(), any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Textos en el tope (canal 40, campana 255, notas 1000) se aceptan")
    void textosEnElTope() {
        Map<String, Object> body = new HashMap<>();
        body.put("fecha", HOY.toString());
        body.put("campana", "c".repeat(255));
        body.put("canal", "a".repeat(40));
        body.put("notas", "n".repeat(1000));
        body.put("montoCrc", 100);
        ResponseEntity<?> resp = ctrl.crearGasto(body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        verify(service).upsertGasto(eq(5L), any(), any(), any(), eq(100), any(), any());
    }
}
