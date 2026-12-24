package com.hotclick.service.producto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Autocompletar producto: cupo diario por negocio")
class ProductoAutocompletarCuotaTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-23T18:00:00Z"), ZoneId.of("America/Costa_Rica"));
    private final LocalDate hoy = LocalDate.of(2026, 12, 23);

    @Test
    @DisplayName("con fila del día y cupo: suma un uso con la llave del negocio")
    void tomaCupo() {
        when(jdbc.update(startsWith("UPDATE"), eq("pa:7"), eq(hoy), eq(3))).thenReturn(1);
        var r = new ProductoAutocompletarCuota(jdbc, reloj, 3).reservar(7L);
        assertThat(r).isNotNull();
        assertThat(r.clave()).isEqualTo("pa:7");
    }

    @Test
    @DisplayName("primer uso del día: crea la fila")
    void creaFila() {
        when(jdbc.update(startsWith("UPDATE"), anyString(), eq(hoy), anyInt())).thenReturn(0);
        when(jdbc.update(startsWith("INSERT"), eq("pa:7"), eq(hoy))).thenReturn(1);
        assertThat(new ProductoAutocompletarCuota(jdbc, reloj, 3).reservar(7L)).isNotNull();
    }

    @Test
    @DisplayName("cupo agotado: otra petición creó la fila y el UPDATE condicional ya no suma -> null")
    void agotado() {
        when(jdbc.update(startsWith("UPDATE"), anyString(), eq(hoy), anyInt())).thenReturn(0);
        when(jdbc.update(startsWith("INSERT"), anyString(), eq(hoy))).thenThrow(new DataIntegrityViolationException("dup"));
        assertThat(new ProductoAutocompletarCuota(jdbc, reloj, 3).reservar(7L)).isNull();
    }

    @Test
    @DisplayName("tope 0 o negocio nulo: nadie usa la función y no se toca la base")
    void topeCeroONegocioNulo() {
        assertThat(new ProductoAutocompletarCuota(jdbc, reloj, 0).reservar(7L)).isNull();
        assertThat(new ProductoAutocompletarCuota(jdbc, reloj, 5).reservar(null)).isNull();
        verify(jdbc, never()).update(anyString(), org.mockito.ArgumentMatchers.<Object[]>any());
    }

    @Test
    @DisplayName("error de base: propaga (fail-closed, no se llama al modelo)")
    void errorDeBase() {
        when(jdbc.update(startsWith("UPDATE"), anyString(), eq(hoy), anyInt())).thenThrow(new IllegalStateException("bd caída"));
        assertThatThrownBy(() -> new ProductoAutocompletarCuota(jdbc, reloj, 3).reservar(7L))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("devolver resta el uso de esa llave y día, y nunca propaga")
    void devuelve() {
        var c = new ProductoAutocompletarCuota(jdbc, reloj, 3);
        c.devolver(new ProductoAutocompletarCuota.Reserva("pa:7", hoy));
        verify(jdbc).update(startsWith("UPDATE"), eq("pa:7"), eq(hoy));
        when(jdbc.update(startsWith("UPDATE"), anyString(), eq(hoy))).thenThrow(new IllegalStateException("x"));
        c.devolver(new ProductoAutocompletarCuota.Reserva("pa:7", hoy));
        c.devolver(null);
    }
}
