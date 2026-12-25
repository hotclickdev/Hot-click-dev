package com.hotclick.service;

import com.hotclick.service.moderacion.JpegConExifParaPruebas;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Completar con IA: la foto va a Claude sin EXIF/GPS, como image/jpeg; una foto rechazada no gasta crédito. Sin red. */
class AiGenerationServiceSinExifTest {

    private final AiQuotaService cuota = mock(AiQuotaService.class);
    private final RestTemplate rest = mock(RestTemplate.class);
    private final AiGenerationService servicio = new AiGenerationService();

    AiGenerationServiceSinExifTest() {
        ReflectionTestUtils.setField(servicio, "apiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(servicio, "model", "modelo-de-prueba");
        ReflectionTestUtils.setField(servicio, "aiQuotaService", cuota);
        ReflectionTestUtils.setField(servicio, "rest", rest);
    }

    @Test
    @SuppressWarnings("unchecked")
    void mandaJpegSinExifNiGps() throws Exception {
        when(cuota.verificarYReservar(1L)).thenReturn(true);
        when(rest.postForEntity(anyString(), any(), eq(String.class))).thenReturn(ResponseEntity.ok("{}"));
        byte[] original = JpegConExifParaPruebas.jpeg(1200, 900, 6);
        try {
            servicio.generarFichaProducto(1L, new MockMultipartFile("imagen", "f.jpg", "image/jpeg", original), null, null);
        } catch (RuntimeException ignorada) {
            // la respuesta simulada está vacía: solo interesa lo que se envió
        }
        ArgumentCaptor<HttpEntity<String>> enviado = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rest).postForEntity(anyString(), enviado.capture(), eq(String.class));
        String json = enviado.getValue().getBody();
        assertThat(json).contains("\"media_type\":\"image/jpeg\"");
        Matcher m = Pattern.compile("\"data\":\"([A-Za-z0-9+/=]+)\"").matcher(json);
        assertThat(m.find()).isTrue();
        assertThat(JpegConExifParaPruebas.limpioDeExifYGps(m.group(1))).isTrue();
    }

    @Test
    void fotoIlegibleNoGastaCreditoNiSale() {
        byte[] falsa = new byte[] { (byte) 0xFF, (byte) 0xD8, 0x00, 0x01, 0x02, 0x03, 0x04, 0x05 };
        assertThatThrownBy(() -> servicio.generarFichaProducto(1L,
                new MockMultipartFile("imagen", "f.jpg", "image/jpeg", falsa), null, null))
            .isInstanceOf(IllegalArgumentException.class);
        verify(cuota, never()).verificarYReservar(any());
        verifyNoInteractions(rest);
    }
}
