package com.hotclick.service.envio.correos;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class CorreosEvidenciaEntregaTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 21, 7, 15);
    private static final LocalDateTime ENVIO = LocalDateTime.of(2026, 12, 15, 16, 0);

    private static CorreosSeguimiento entregado(LocalDateTime fecha) {
        return new CorreosSeguimiento(CorreosSeguimiento.Estado.ENTREGADO, fecha);
    }

    @Test
    void entregadoConFechaCreibleEsEvidencia() {
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(entregado(AHORA.minusDays(1)), ENVIO, AHORA)).isTrue();
    }

    @Test
    void entregaElMismoDiaDelEnvioAunqueAHoraMasTempranaCuenta() {
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(entregado(ENVIO.withHour(0)), ENVIO, AHORA)).isTrue();
    }

    @Test
    void sinFechaDeEnvioBastaConLaEntrega() {
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(entregado(AHORA), null, AHORA)).isTrue();
    }

    @Test
    void entregadoSinFechaNoEsEvidencia() {
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(entregado(null), ENVIO, AHORA)).isFalse();
    }

    @Test
    void fechaDeEntregaEnElFuturoNoEsEvidencia() {
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(entregado(AHORA.plusMinutes(1)), ENVIO, AHORA)).isFalse();
    }

    @Test
    void entregaAntesDelDespachoNoEsEvidencia() {
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(entregado(ENVIO.minusDays(1)), ENVIO, AHORA)).isFalse();
    }

    @Test
    void enTransitoDevueltoOSinDatosNoSonEvidencia() {
        for (CorreosSeguimiento.Estado estado : new CorreosSeguimiento.Estado[] {
                CorreosSeguimiento.Estado.EN_TRANSITO, CorreosSeguimiento.Estado.DEVUELTO,
                CorreosSeguimiento.Estado.SIN_DATOS}) {
            assertThat(CorreosEvidenciaEntrega.hayEvidencia(new CorreosSeguimiento(estado, AHORA), ENVIO, AHORA))
                .as(estado.name()).isFalse();
        }
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(null, ENVIO, AHORA)).isFalse();
    }

    @Test
    void estadoNuloSeTrataComoSinDatos() {
        assertThat(new CorreosSeguimiento(null, AHORA).estado()).isEqualTo(CorreosSeguimiento.Estado.SIN_DATOS);
    }

    @Test
    void clienteNoIntegradoNuncaDaEvidencia() {
        CorreosSeguimiento r = new CorreosSeguimientoNoIntegrado().consultar("GUIA-FALSA-1");
        assertThat(r.estado()).isEqualTo(CorreosSeguimiento.Estado.SIN_DATOS);
        assertThat(CorreosEvidenciaEntrega.hayEvidencia(r, ENVIO, AHORA)).isFalse();
    }
}
