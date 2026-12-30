package com.hotclick.service.envio.correos;

import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** El job con un cliente de Correos falso: nunca se llama a Correos de verdad. */
class CorreosCierreAutoJobTest {

    private static final ZonedDateTime AHORA_CR = ZonedDateTime.of(2026, 12, 21, 7, 15, 0, 0, Constants.ZONA_CR);
    private static final LocalDateTime AHORA = AHORA_CR.toLocalDateTime();
    private static final LocalDateTime ENVIO = AHORA.minusDays(3);

    private final CorreosCierreAutoService cierre = mock(CorreosCierreAutoService.class);
    private ClienteFalso correos;

    /** Responde lo que se le cargue por guía y anota qué guías se consultaron. */
    static final class ClienteFalso implements CorreosSeguimientoCliente {
        final Map<String, CorreosSeguimiento> respuestas = new HashMap<>();
        final List<String> consultadas = new ArrayList<>();

        @Override
        public CorreosSeguimiento consultar(String numeroGuia) {
            consultadas.add(numeroGuia);
            if ("GUIA-ROTA".equals(numeroGuia)) throw new IllegalStateException("caída simulada");
            return respuestas.getOrDefault(numeroGuia, CorreosSeguimiento.sinDatos());
        }
    }

    @BeforeEach
    void setUp() {
        correos = new ClienteFalso();
    }

    private CorreosCierreAutoJob job(boolean habilitado) {
        return new CorreosCierreAutoJob(cierre, correos, habilitado, 45, 300,
            Clock.fixed(AHORA_CR.toInstant(), Constants.ZONA_CR));
    }

    private static CandidatoCierreCorreos candidato(long id, String guia) {
        return new CandidatoCierreCorreos(id, guia, ENVIO);
    }

    private static CorreosSeguimiento entregado(LocalDateTime fecha) {
        return new CorreosSeguimiento(CorreosSeguimiento.Estado.ENTREGADO, fecha);
    }

    @Test
    void apagadoNoConsultaNiCierraNada() {
        assertThat(job(false).ejecutar()).isZero();
        verifyNoInteractions(cierre);
        assertThat(correos.consultadas).isEmpty();
    }

    @Test
    void cierraSoloLosQueTienenEvidenciaDeEntrega() {
        CandidatoCierreCorreos conEntrega = candidato(1L, "GUIA-1");
        CandidatoCierreCorreos enTransito = candidato(2L, "GUIA-2");
        CandidatoCierreCorreos devuelto = candidato(3L, "GUIA-3");
        CandidatoCierreCorreos sinFecha = candidato(4L, "GUIA-4");
        CandidatoCierreCorreos sinDatos = candidato(5L, "GUIA-5");
        when(cierre.candidatos(AHORA.minusDays(45), 300))
            .thenReturn(List.of(conEntrega, enTransito, devuelto, sinFecha, sinDatos));
        CorreosSeguimiento entrega = entregado(AHORA.minusDays(1));
        correos.respuestas.put("GUIA-1", entrega);
        correos.respuestas.put("GUIA-2", new CorreosSeguimiento(CorreosSeguimiento.Estado.EN_TRANSITO, null));
        correos.respuestas.put("GUIA-3", new CorreosSeguimiento(CorreosSeguimiento.Estado.DEVUELTO, AHORA));
        correos.respuestas.put("GUIA-4", entregado(null));
        when(cierre.cerrar(conEntrega, entrega)).thenReturn(true);

        assertThat(job(true).ejecutar()).isEqualTo(1);

        verify(cierre).cerrar(conEntrega, entrega);
        verify(cierre, never()).cerrar(eq(enTransito), any());
        verify(cierre, never()).cerrar(eq(devuelto), any());
        verify(cierre, never()).cerrar(eq(sinFecha), any());
        verify(cierre, never()).cerrar(eq(sinDatos), any());
        assertThat(correos.consultadas).containsExactly("GUIA-1", "GUIA-2", "GUIA-3", "GUIA-4", "GUIA-5");
    }

    @Test
    void unaGuiaQueFallaNoFrenaLasDemas() {
        CandidatoCierreCorreos rota = candidato(1L, "GUIA-ROTA");
        CandidatoCierreCorreos buena = candidato(2L, "GUIA-OK");
        when(cierre.candidatos(any(), any(Integer.class))).thenReturn(List.of(rota, buena));
        CorreosSeguimiento entrega = entregado(AHORA.minusHours(5));
        correos.respuestas.put("GUIA-OK", entrega);
        when(cierre.cerrar(buena, entrega)).thenReturn(true);

        assertThat(job(true).ejecutar()).isEqualTo(1);
        verify(cierre).cerrar(buena, entrega);
    }

    @Test
    void siElCierreFallaSeSigueConElSiguiente() {
        CandidatoCierreCorreos a = candidato(1L, "GUIA-A");
        CandidatoCierreCorreos b = candidato(2L, "GUIA-B");
        when(cierre.candidatos(any(), any(Integer.class))).thenReturn(List.of(a, b));
        CorreosSeguimiento entrega = entregado(AHORA.minusHours(2));
        correos.respuestas.put("GUIA-A", entrega);
        correos.respuestas.put("GUIA-B", entrega);
        when(cierre.cerrar(a, entrega)).thenThrow(new IllegalArgumentException("transición inválida"));
        when(cierre.cerrar(b, entrega)).thenReturn(true);

        assertThat(job(true).ejecutar()).isEqualTo(1);
    }

    @Test
    void pedidoYaCerradoPorOtroNoCuentaComoCerrado() {
        CandidatoCierreCorreos a = candidato(1L, "GUIA-A");
        when(cierre.candidatos(any(), any(Integer.class))).thenReturn(List.of(a));
        CorreosSeguimiento entrega = entregado(AHORA.minusHours(2));
        correos.respuestas.put("GUIA-A", entrega);
        when(cierre.cerrar(a, entrega)).thenReturn(false);

        assertThat(job(true).ejecutar()).isZero();
    }

    @Test
    void conElClienteNoIntegradoNoCierraNadaAunqueEsteEncendido() {
        when(cierre.candidatos(any(), any(Integer.class))).thenReturn(List.of(candidato(1L, "GUIA-1")));
        CorreosCierreAutoJob job = new CorreosCierreAutoJob(cierre, new CorreosSeguimientoNoIntegrado(), true, 45,
            300, Clock.fixed(AHORA_CR.toInstant(), Constants.ZONA_CR));

        assertThat(job.ejecutar()).isZero();
        verify(cierre, never()).cerrar(any(), any());
    }

    @Test
    void laVentanaUsaElRelojDeCostaRica() {
        Clock utcMedianoche = Clock.fixed(ZonedDateTime.of(2026, 12, 21, 3, 0, 0, 0, java.time.ZoneOffset.UTC)
            .toInstant(), Constants.ZONA_CR);
        when(cierre.candidatos(any(), any(Integer.class))).thenReturn(List.of());
        new CorreosCierreAutoJob(cierre, correos, true, 10, 50, utcMedianoche).ejecutar();
        // 03:00 UTC = 21:00 del día anterior en Costa Rica (UTC-6).
        verify(cierre).candidatos(LocalDateTime.of(2026, 12, 10, 21, 0), 50);
    }
}
