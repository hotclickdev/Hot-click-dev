package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.service.ExtraccionService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.ai.CupoIaHerramientas;
import com.hotclick.service.moderacion.JpegConExifParaPruebas;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Extracción (Vision + Claude): la foto sale sin EXIF/GPS; si no se puede leer, no sale nada. Sin IA real. */
class ExtraccionControllerSinExifTest {

    private final ExtraccionService servicio = mock(ExtraccionService.class);
    private final CompanyScope companyScope = mock(CompanyScope.class);
    private final CupoIaHerramientas cupoIa = mock(CupoIaHerramientas.class);
    private final ExtraccionController controller = new ExtraccionController();

    ExtraccionControllerSinExifTest() {
        ReflectionTestUtils.setField(controller, "extraccionService", servicio);
        ReflectionTestUtils.setField(controller, "visionService", mock(GoogleVisionService.class));
        ReflectionTestUtils.setField(controller, "companyScope", companyScope);
        ReflectionTestUtils.setField(controller, "cupoIa", cupoIa);
    }

    @Test
    @SuppressWarnings("unchecked")
    void analizarEnviaLaFotoSinExif() throws Exception {
        byte[] original = JpegConExifParaPruebas.jpeg(1200, 900);
        controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", original), null);
        ArgumentCaptor<String> b64 = ArgumentCaptor.forClass(String.class);
        verify(servicio).extraer(b64.capture(), any());
        assertThat(JpegConExifParaPruebas.limpioDeExifYGps(b64.getValue())).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void detallesProductoEnviaLasFotosSinExif() throws Exception {
        byte[] original = JpegConExifParaPruebas.jpeg(1200, 900);
        controller.detallesProducto(List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", original)));
        ArgumentCaptor<List<String>> lista = ArgumentCaptor.forClass(List.class);
        verify(servicio).extraerDetallesProducto(lista.capture(), any(), any());
        assertThat(lista.getValue()).hasSize(1);
        assertThat(JpegConExifParaPruebas.limpioDeExifYGps(lista.getValue().get(0))).isTrue();
    }

    @Test
    void siNoSePuedeLeerNoSeEnviaElOriginal() throws Exception {
        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", "no es imagen".getBytes()), null);
        assertThat(r.getStatusCode().is4xxClientError()).isTrue();
        verify(servicio, never()).extraer(anyString(), any());
        controller.detallesProducto(List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", "no es imagen".getBytes())));
        verify(servicio, never()).extraerDetallesProducto(anyList(), any(), any());
    }

    @Test
    void masDeCincoImagenesSeRechaza() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(100, 100);
        var seis = java.util.stream.IntStream.range(0, 6)
            .mapToObj(i -> (org.springframework.web.multipart.MultipartFile) new MockMultipartFile("imagenes", "f" + i + ".jpg", "image/jpeg", jpeg)).toList();
        var r = controller.detallesProducto(seis);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).extraerDetallesProducto(anyList(), any(), any());
    }

    @Test
    void archivoMayorADiezMbSeRechazaAntesDeLeerlo() throws Exception {
        byte[] grande = new byte[10 * 1024 * 1024 + 1];
        grande[0] = (byte) 0xFF;
        grande[1] = (byte) 0xD8;
        grande[2] = (byte) 0xFF;
        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", grande), null);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).extraer(anyString(), any());
        var r2 = controller.detallesProducto(List.of(
            new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", grande)));
        assertThat(r2.getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).extraerDetallesProducto(anyList(), any(), any());
    }

    @Test
    void archivoMayorADiezMbNoSeLeeCompleto() throws Exception {
        var file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(10L * 1024 * 1024 + 1);
        when(file.getContentType()).thenReturn("image/jpeg");
        controller.analizar(file, null);
        controller.detallesProducto(List.of(file));
        verify(file, never()).getBytes();
        verify(file, never()).getInputStream();
    }

    @Test
    void imagenJpegConBytesDeTextoSeRechaza() throws Exception {
        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", "no es imagen".getBytes()), null);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).extraer(anyString(), any());
        var r2 = controller.detallesProducto(List.of(
            new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", "no es imagen".getBytes())));
        assertThat(r2.getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).extraerDetallesProducto(anyList(), any(), any());
    }

    @Test
    void siElProveedorFallaSeDevuelveElCupoMensualUnaVez() throws Exception {
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(servicio.extraer(anyString(), any())).thenThrow(new IllegalStateException("proveedor caído"));
        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", JpegConExifParaPruebas.jpeg(300, 200)), null);
        assertThat(r.getStatusCode().is4xxClientError()).isTrue();
        verify(cupoIa, times(1)).reservar(7L, CupoIaHerramientas.Herramienta.EXTRACCION);
        verify(cupoIa, times(1)).devolver(7L);
    }

    @Test
    void siElProveedorFallaEnDetallesSeDevuelveElCupoMensualUnaVez() throws Exception {
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(servicio.extraerDetallesProducto(anyList(), any(), any())).thenThrow(new IllegalStateException("proveedor caído"));
        var r = controller.detallesProducto(List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", JpegConExifParaPruebas.jpeg(300, 200))));
        assertThat(r.getStatusCode().is2xxSuccessful()).isTrue();
        verify(cupoIa, times(1)).reservar(7L, CupoIaHerramientas.Herramienta.EXTRACCION);
        verify(cupoIa, times(1)).devolver(7L);
    }

    @Test
    void imagenInvalidaNoConsumeElTopePorMinuto() throws Exception {
        when(companyScope.getCurrentEmpresaId()).thenReturn(7L);
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        var vacia = new MockMultipartFile("imagen", "v.jpg", "image/jpeg", new byte[0]);
        for (int i = 0; i < 10; i++)
            assertThat(controller.analizar(vacia, null).getStatusCode().value()).isEqualTo(400);
        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", JpegConExifParaPruebas.jpeg(300, 200)), null);
        assertThat(r.getStatusCode().value()).isNotEqualTo(429);
        verify(servicio).extraer(anyString(), any());
    }
}
