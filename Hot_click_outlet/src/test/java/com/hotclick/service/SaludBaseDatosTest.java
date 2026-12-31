package com.hotclick.service;

import com.hotclick.controller.HealthController;
import com.hotclick.service.whatsapp.WhatsAppOperacionStatus;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SaludBaseDatosTest {

    private static final class RelojManual extends Clock {
        private long ms = 1_000_000;

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(ms); }
    }

    private final DataSource dataSource = mock(DataSource.class);
    private final RelojManual reloj = new RelojManual();
    private final SaludBaseDatos salud = new SaludBaseDatos(dataSource, reloj);

    private Connection conexionValida(boolean valida) throws SQLException {
        Connection conexion = mock(Connection.class);
        when(conexion.isValid(anyInt())).thenReturn(valida);
        when(dataSource.getConnection()).thenReturn(conexion);
        return conexion;
    }

    @Test
    void baseArriba_respondeYDevuelveLaConexion() throws SQLException {
        Connection conexion = conexionValida(true);

        assertThat(salud.responde()).isTrue();
        verify(conexion).close();
    }

    @Test
    void sinConexion_daFalsoSinPropagarElError() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("host interno"));

        assertThat(salud.responde()).isFalse();
    }

    @Test
    void llamadasSeguidas_noVuelvenAConsultarHastaQueVence() throws SQLException {
        conexionValida(true);

        for (int i = 0; i < 50; i++) salud.responde();
        verify(dataSource, times(1)).getConnection();

        reloj.ms += 10_000;
        salud.responde();
        verify(dataSource, times(2)).getConnection();
    }

    @Test
    void cuandoLaBaseSeCae_lasRutasDicenDownCon503() throws SQLException {
        conexionValida(false);
        HealthController controller = new HealthController(mock(WhatsAppOperacionStatus.class), salud);

        var respuesta = controller.baseDeDatos();

        assertThat(respuesta.getStatusCode().value()).isEqualTo(503);
        assertThat(respuesta.getBody()).containsEntry("db", "DOWN").containsEntry("status", "DOWN").hasSize(2);
        assertThat(controller.health()).containsEntry("status", "UP");
    }
}
