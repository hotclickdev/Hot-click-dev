package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.service.ExtraccionService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.ai.CupoIaHerramientas;
import com.hotclick.service.ai.CupoIaHerramientas.Herramienta;
import com.hotclick.service.moderacion.JpegConExifParaPruebas;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Extracción (analizar y detalles-producto): la consulta del cupo mensual se devuelve si el proveedor de IA
 * falla, igual que en el catálogo (CatalogoClaudeClient); con respuesta del proveedor no se devuelve. Sin IA real.
 */
class ExtraccionControllerCupoTest {

    private final ExtraccionService servicio = mock(ExtraccionService.class);
    private final CupoIaHerramientas cupo = mock(CupoIaHerramientas.class);
    private final ExtraccionController controller = new ExtraccionController();

    ExtraccionControllerCupoTest() {
        ReflectionTestUtils.setField(controller, "extraccionService", servicio);
        ReflectionTestUtils.setField(controller, "visionService", mock(GoogleVisionService.class));
        CompanyScope companyScope = mock(CompanyScope.class);
        ReflectionTestUtils.setField(controller, "companyScope", companyScope);
        ReflectionTestUtils.setField(controller, "cupoIa", cupo);
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(7L);
    }

    @Test
    void siElProveedorDeIaFallaSeDevuelveLaConsultaDelMes() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        when(servicio.extraer(anyString(), any()))
            .thenThrow(new RuntimeException("El servicio de IA no respondió"));
        when(servicio.extraerDetallesProducto(anyList(), any(), any()))
            .thenThrow(new RuntimeException("El servicio de IA no respondió"));

        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), null);
        assertThat(r.getStatusCode().is4xxClientError()).isTrue();
        var rDetalles = controller.detallesProducto(
            List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", jpeg)));
        assertThat(rDetalles.getStatusCode().is2xxSuccessful()).isTrue();

        var orden = inOrder(cupo);
        orden.verify(cupo).reservar(7L, Herramienta.EXTRACCION);
        orden.verify(cupo).devolver(7L);
        orden.verify(cupo).reservar(7L, Herramienta.EXTRACCION);
        orden.verify(cupo).devolver(7L);
    }

    @Test
    void siLaIaRespondeLaConsultaQuedaGastada() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        when(servicio.extraer(anyString(), any())).thenReturn(new ExtraccionService.ResultadoExtraccion());
        when(servicio.extraerDetallesProducto(anyList(), any(), any()))
            .thenReturn(new ExtraccionService.DetallesProducto());

        assertThat(controller.analizar(
            new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), null).getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(controller.detallesProducto(
            List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", jpeg))).getStatusCode().is2xxSuccessful()).isTrue();

        verify(cupo, times(2)).reservar(7L, Herramienta.EXTRACCION);
        verify(cupo, never()).devolver(any());
    }
}
