package com.hotclick.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BccrServiceFalloRecordadoTest {

    private static final String XML_CON_DATO =
        "<ING_Nivel3><NUM_VALOR>535.55</NUM_VALOR></ING_Nivel3>";
    private static final String XML_SIN_DATO = "<ING_Nivel3></ING_Nivel3>";

    private final AtomicLong tiempo = new AtomicLong(1_000_000L);
    private final RestTemplate rest = mock(RestTemplate.class);

    private BccrService servicio() {
        BccrService servicio = new BccrService();
        ReflectionTestUtils.setField(servicio, "fallback", 530);
        ReflectionTestUtils.setField(servicio, "restTemplate", rest);
        servicio.reloj = tiempo::get;
        return servicio;
    }

    @Test
    void aciertoRecordadoUnaSolaRed() {
        when(rest.getForObject(anyString(), eq(String.class))).thenReturn(XML_CON_DATO);
        BccrService servicio = servicio();

        assertThat(servicio.getTipoCambioVenta()).isEqualTo(535);
        assertThat(servicio.getTipoCambioVenta()).isEqualTo(535);

        verify(rest, times(1)).getForObject(anyString(), eq(String.class));
    }

    @Test
    void falloRecordadoDiezLlamadasUnaSolaRed() {
        when(rest.getForObject(anyString(), eq(String.class)))
            .thenThrow(new RuntimeException("BCCR caido"));
        BccrService servicio = servicio();

        for (int i = 0; i < 10; i++) {
            assertThat(servicio.getTipoCambioVenta()).isEqualTo(530);
        }

        verify(rest, times(1)).getForObject(anyString(), eq(String.class));
    }

    @Test
    void respuestaSinDatoRecuerdaElFallo() {
        when(rest.getForObject(anyString(), eq(String.class))).thenReturn(XML_SIN_DATO);
        BccrService servicio = servicio();

        assertThat(servicio.getTipoCambioVenta()).isEqualTo(530);
        assertThat(servicio.getTipoCambioVenta()).isEqualTo(530);

        verify(rest, times(1)).getForObject(anyString(), eq(String.class));
    }

    @Test
    void reintentoPasadoElMinuto() {
        when(rest.getForObject(anyString(), eq(String.class)))
            .thenThrow(new RuntimeException("BCCR caido"));
        BccrService servicio = servicio();

        assertThat(servicio.getTipoCambioVenta()).isEqualTo(530);
        verify(rest, times(1)).getForObject(anyString(), eq(String.class));

        reset(rest);
        when(rest.getForObject(anyString(), eq(String.class))).thenReturn(XML_CON_DATO);
        tiempo.addAndGet(61_000L);

        assertThat(servicio.getTipoCambioVenta()).isEqualTo(535);
        verify(rest, times(1)).getForObject(anyString(), eq(String.class));
    }

    @Test
    void dosHilosALaVezUsanElRespaldoSinEsperar() throws Exception {
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch bloqueo = new CountDownLatch(1);
        doAnswer(inv -> {
            dentro.countDown();
            bloqueo.await(5, TimeUnit.SECONDS);
            throw new RuntimeException("BCCR caido");
        }).when(rest).getForObject(anyString(), eq(String.class));
        BccrService servicio = servicio();

        Thread primero = new Thread(() -> servicio.getTipoCambioVenta());
        primero.start();
        assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();

        long inicio = System.nanoTime();
        int segundo = servicio.getTipoCambioVenta();
        long esperaMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);

        assertThat(segundo).isEqualTo(530);
        assertThat(esperaMs).isLessThan(1000L);

        bloqueo.countDown();
        primero.join(5000);
        assertThat(primero.isAlive()).isFalse();

        verify(rest, times(1)).getForObject(anyString(), eq(String.class));
    }
}
