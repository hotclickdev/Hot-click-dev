package com.hotclick.service.email;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("NotificacionCorreoLogService — reserva única por (tipo, referencia, destinatario)")
class NotificacionCorreoLogServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final NotificacionCorreoLogService servicio = new NotificacionCorreoLogService(jdbc);

    @Test
    @DisplayName("La primera reserva inserta la fila y devuelve true; si la fila ya existe (ON CONFLICT DO NOTHING) devuelve false")
    void primeraReservaGanaYLaSegundaNo() {
        when(jdbc.update(contains("ON CONFLICT"), eq("REEMBOLSO_CONFIRMADO"), eq("PAGO"), eq(70L), eq("COMPRADOR")))
            .thenReturn(1, 0);

        assertThat(servicio.reclamar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "COMPRADOR")).isTrue();
        assertThat(servicio.reclamar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "COMPRADOR")).isFalse();
    }

    @Test
    @DisplayName("Sin referencia no reserva ni toca la base")
    void sinReferencia() {
        assertThat(servicio.reclamar("REEMBOLSO_CONFIRMADO", "PAGO", null, "COMPRADOR")).isFalse();
        servicio.liberar("REEMBOLSO_CONFIRMADO", "PAGO", null, "COMPRADOR");

        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Liberar borra la reserva de esa clave exacta, para poder reintentar")
    void liberarBorraLaClave() {
        servicio.liberar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "NEGOCIO");

        verify(jdbc).update(contains("DELETE FROM hot_click_notificacion_correo_log"),
            eq("REEMBOLSO_CONFIRMADO"), eq("PAGO"), eq(70L), eq("NEGOCIO"));
    }

    @Test
    @DisplayName("La tabla solo guarda el rol del destinatario: ni correos ni nombres")
    void noGuardaDatosPersonales() {
        servicio.reclamar("REEMBOLSO_CONFIRMADO", "PAGO", 70L, "COMPRADOR");
        verify(jdbc).update(anyString(), eq("REEMBOLSO_CONFIRMADO"), eq("PAGO"), eq(70L), eq("COMPRADOR"));
    }
}
