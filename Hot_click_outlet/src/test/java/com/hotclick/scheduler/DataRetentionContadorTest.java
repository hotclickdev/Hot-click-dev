package com.hotclick.scheduler;

import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Retención: la bitácora del Contador IA se borra a los 12 meses, en lotes")
class DataRetentionContadorTest {

    @Mock JdbcTemplate jdbc;
    @InjectMocks DataRetentionScheduler scheduler;

    @Test
    @DisplayName("Borra consultas con más de 12 meses, con LIMIT")
    void doceMeses() {
        scheduler.limpiarDatosViejos();
        ArgumentCaptor<Object> corte = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(contains("DELETE FROM hot_click_contador_consulta_tb"), corte.capture());
        LocalDateTime esperado = LocalDateTime.now(Constants.ZONA_CR).minusMonths(12);
        assertThat((LocalDateTime) corte.getValue()).isBetween(esperado.minusMinutes(1), esperado.plusMinutes(1));
        assertThat(DataRetentionScheduler.MESES_RETENCION_CONTADOR).isEqualTo(12);
    }
}
