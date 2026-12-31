package com.hotclick.controller;

import com.hotclick.service.FeatureFlagService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiControlMesConsultadoTest {

    private AiControlController controlador(List<Map<String, Object>> filas) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(filas);
        AiControlController c = new AiControlController();
        ReflectionTestUtils.setField(c, "jdbc", jdbc);
        ReflectionTestUtils.setField(c, "flagService", mock(FeatureFlagService.class));
        return c;
    }

    private Map<String, Object> fila() {
        Map<String, Object> fila = new HashMap<>();
        fila.put("id_empresa",            9L);
        fila.put("nombre_empresa",        "Cafe Luna Sociedad Anonima");
        fila.put("nombre_comercial",      "Café Luna");
        fila.put("plan_saas",             "PYME");
        fila.put("plan_nombre",           "PYME");
        fila.put("max_creditos_ai",       100);
        fila.put("llamadas",              5);
        fila.put("tokens_entrada",        1000L);
        fila.put("tokens_salida",         500L);
        fila.put("tokens_cache_lectura",  0L);
        fila.put("tokens_cache_escritura",0L);
        return fila;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> cuerpo(AiControlController c, Integer anio, Integer mes) {
        ResponseEntity<?> r = c.dashboard(anio, mes);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        return (Map<String, Object>) r.getBody();
    }

    @Test
    void mesPasado_respondeMesConsultado() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(2026), eq(3))).thenReturn(List.of(fila()));
        AiControlController c = new AiControlController();
        ReflectionTestUtils.setField(c, "jdbc", jdbc);
        ReflectionTestUtils.setField(c, "flagService", mock(FeatureFlagService.class));

        assertThat(cuerpo(c, 2026, 3).get("mes")).isEqualTo("2026-03");
    }

    @Test
    void soloAnio_mesTieneMesActualDeCostaRica() {
        String esperado = String.format("%04d-%02d", 2025,
            LocalDate.now(Constants.ZONA_CR).getMonthValue());
        assertThat(cuerpo(controlador(List.of(fila())), 2025, null).get("mes")).isEqualTo(esperado);
    }

    @Test
    void soloMes_mesTieneAnioActualDeCostaRica() {
        String esperado = String.format("%04d-%02d",
            LocalDate.now(Constants.ZONA_CR).getYear(), 7);
        assertThat(cuerpo(controlador(List.of(fila())), null, 7).get("mes")).isEqualTo(esperado);
    }

    @Test
    void sinParametros_mesEsElActualDeCostaRica() {
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        String esperado = String.format("%04d-%02d", hoy.getYear(), hoy.getMonthValue());
        assertThat(cuerpo(controlador(List.of(fila())), null, null).get("mes")).isEqualTo(esperado);
    }
}
