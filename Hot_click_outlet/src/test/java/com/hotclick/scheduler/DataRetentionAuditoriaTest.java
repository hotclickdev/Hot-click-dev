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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Retención de auditoría: 90 días, y 5 años solo lo forzado")
class DataRetentionAuditoriaTest {

    @Mock JdbcTemplate jdbc;
    @InjectMocks DataRetentionScheduler scheduler;

    @Test
    @DisplayName("Solo el reembolso y la cancelación forzados se guardan 5 años; el resto sigue en 90 días")
    void forzadosCincoAnios() {
        scheduler.limpiarDatosViejos();
        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(contains("WHERE fecha < ? AND (accion NOT IN (?, ?) OR fecha < ?) LIMIT 500"),
            args.capture(), args.capture(), args.capture(), args.capture());
        List<Object> v = args.getAllValues();
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        assertThat((LocalDateTime) v.get(0)).isBetween(ahora.minusDays(90).minusMinutes(1), ahora.minusDays(90));
        assertThat(v.subList(1, 3)).containsExactlyInAnyOrder("REEMBOLSO_ONVO_FORZADO", "PEDIDO_CANCELACION_FORZADA");
        assertThat((LocalDateTime) v.get(3)).isBetween(ahora.minusYears(5).minusMinutes(1), ahora.minusYears(5));
    }
}
