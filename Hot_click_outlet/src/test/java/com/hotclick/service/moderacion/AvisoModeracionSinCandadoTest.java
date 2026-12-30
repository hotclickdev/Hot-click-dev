package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.TelegramService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** Los envíos a Telegram no ocurren con el candado tomado: un envío lento no bloquea a las demás subidas. */
class AvisoModeracionSinCandadoTest {

    private TelegramService telegram;
    private RelojMovil reloj;
    private AvisoModeracionAdmin aviso;
    private final List<Registro> registros = new ArrayList<>();

    @BeforeEach
    void setUp() {
        telegram = mock(TelegramService.class);
        reloj = new RelojMovil(Instant.parse("2026-12-01T12:00:00Z"));
        aviso = new AvisoModeracionAdmin(telegram, "https://hotclick.lat", 3, Duration.ofMinutes(15), reloj);
        registrarEnvios(aviso);
    }

    /** Registra cada envío indicando si el candado de la instancia probada estaba tomado. */
    private void registrarEnvios(AvisoModeracionAdmin objetivo) {
        doAnswer(inv -> {
            registros.add(new Registro((String) inv.getArgument(0), Thread.holdsLock(objetivo)));
            return null;
        }).when(telegram).enviar(anyString());
    }

    private static ImagenModerada fila(long id, String motivo) {
        ImagenModerada f = new ImagenModerada();
        f.setId(id);
        f.setEstado(ImagenModerada.RECHAZADA);
        f.setMotivo(motivo);
        f.setModo("activo");
        f.setEmpresaId(42L);
        f.setUsuarioId(77L);
        f.setAnalizadoEn(LocalDateTime.of(2026, 12, 1, 6, 30));
        return f;
    }

    @Test
    @DisplayName("el resumen y el aviso suelto se envían fuera del candado, primero el resumen")
    void enviaFueraDelCandadoYEnOrden() {
        for (long i = 1; i <= 4; i++) aviso.avisar(fila(i, PoliticaModeracionImagen.MOTIVO_SEXUAL));
        registros.clear();
        reloj.avanzar(Duration.ofMinutes(16));
        aviso.avisar(fila(5L, PoliticaModeracionImagen.MOTIVO_GORE));

        assertThat(registros).hasSize(2);
        assertThat(registros.get(0).texto).contains("agrupados");
        assertThat(registros.get(0).conCandado).isFalse();
        assertThat(registros.get(1).texto).contains("Filtro de imágenes: rechazo grave");
        assertThat(registros.get(1).conCandado).isFalse();
    }

    @Test
    @DisplayName("al vencer la ventana el resumen pendiente sale primero y el caso nuevo sale suelto, ambos sin candado")
    void resumenPendienteYNuevoCasoSuelto() {
        AvisoModeracionAdmin maximoUno = new AvisoModeracionAdmin(
            telegram, "https://hotclick.lat", 1, Duration.ofMinutes(15), reloj);
        registrarEnvios(maximoUno);
        registros.clear();
        maximoUno.avisar(fila(1L, PoliticaModeracionImagen.MOTIVO_SEXUAL));
        maximoUno.avisar(fila(2L, PoliticaModeracionImagen.MOTIVO_DROGAS)); // se agrupa
        assertThat(registros).hasSize(1);
        registros.clear();

        reloj.avanzar(Duration.ofMinutes(16));
        maximoUno.avisar(fila(3L, PoliticaModeracionImagen.MOTIVO_GORE));

        assertThat(registros).hasSize(2);
        assertThat(registros.get(0).texto).contains("agrupados").contains("#2");
        assertThat(registros.get(0).conCandado).isFalse();
        assertThat(registros.get(1).texto).contains("Violencia o gore");
        assertThat(registros.get(1).conCandado).isFalse();
    }

    private static final class Registro {
        final String texto;
        final boolean conCandado;

        Registro(String texto, boolean conCandado) {
            this.texto = texto;
            this.conCandado = conCandado;
        }
    }

    /** Reloj de prueba que se puede adelantar. */
    private static final class RelojMovil extends Clock {
        private Instant ahora;

        RelojMovil(Instant inicio) { this.ahora = inicio; }

        void avanzar(Duration d) { ahora = ahora.plus(d); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override public Clock withZone(ZoneId zone) { return this; }

        @Override public Instant instant() { return ahora; }
    }
}
