package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Filtro de personalizados en las consultas de inventario")
@ExtendWith(MockitoExtension.class)
class InventoryForecastServiceTest {

    private static final long EMPRESA = 7L;

    @Mock private JdbcTemplate jdbc;

    @InjectMocks private InventoryForecastService service;

    @Test
    @DisplayName("Stock en riesgo excluye productos personalizados")
    void productosEnRiesgoExcluyePersonalizados() {
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(), anyLong()))
            .thenReturn(java.util.List.of());

        service.productosEnRiesgo(EMPRESA);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), anyLong());
        assertThat(sql.getValue()).contains("COALESCE(p.es_personalizado, false) = false");
    }
}
