package com.hotclick.controller;

import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ExtraccionService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.PrecioSugeridoService;
import com.hotclick.service.PublicacionFacebookService;
import com.hotclick.service.ai.CupoIaHerramientas;
import com.hotclick.service.ai.CupoIaHerramientas.Herramienta;
import com.hotclick.service.moderacion.JpegConExifParaPruebas;
import com.hotclick.service.storage.StorageImageValidator;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Extracción (analizar y detalles-producto): la consulta del cupo mensual se devuelve si el proveedor de IA
 * falla, igual que en el catálogo (CatalogoClaudeClient); con respuesta del proveedor no se devuelve. El
 * proveedor caído no lanza — el servicio real devuelve el resultado marcado ({@code proveedorFallo}):
 * Vision responde {@code conFallo()} y Gemini llega null. Sin IA real.
 */
class ExtraccionControllerCupoTest {

    private final ExtraccionService servicio = mock(ExtraccionService.class);
    private final CupoIaHerramientas cupo = mock(CupoIaHerramientas.class);
    private final CompanyScope companyScope = mock(CompanyScope.class);
    private final ProductoRepository productoRepo = mock(ProductoRepository.class);
    private final PrecioSugeridoService precioService = mock(PrecioSugeridoService.class);
    private final PublicacionFacebookService publicacionService = mock(PublicacionFacebookService.class);
    private final ExtraccionController controller = new ExtraccionController();

    ExtraccionControllerCupoTest() {
        ReflectionTestUtils.setField(controller, "extraccionService", servicio);
        ReflectionTestUtils.setField(controller, "visionService", mock(GoogleVisionService.class));
        ReflectionTestUtils.setField(controller, "companyScope", companyScope);
        ReflectionTestUtils.setField(controller, "cupoIa", cupo);
        ReflectionTestUtils.setField(controller, "productoRepo", productoRepo);
        ReflectionTestUtils.setField(controller, "precioService", precioService);
        ReflectionTestUtils.setField(controller, "publicacionService", publicacionService);
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(7L);
    }

    @Test
    void siElProveedorDeIaFallaSeDevuelveLaConsultaDelMes() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        var sinVision = new ExtraccionService.ResultadoExtraccion();
        sinVision.proveedorFallo = true;
        when(servicio.extraer(anyString(), any())).thenReturn(sinVision);
        var sinGemini = new ExtraccionService.DetallesProducto();
        sinGemini.proveedorFallo = true;
        when(servicio.extraerDetallesProducto(anyList(), any(), any())).thenReturn(sinGemini);

        assertThat(controller.analizar(
            new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), null)
            .getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(controller.detallesProducto(
            List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", jpeg)))
            .getStatusCode().is2xxSuccessful()).isTrue();

        verify(cupo, times(2)).reservar(7L, Herramienta.EXTRACCION);
        verify(cupo, times(2)).devolver(7L);
        verifyNoMoreInteractions(cupo);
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

    @Test
    void siLaIaRespondioYFallaAlGuardarLaConsultaQuedaGastada() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        Producto producto = new Producto();
        producto.setId(5L);
        when(companyScope.requireEmpresaId()).thenReturn(7L);
        when(productoRepo.findByIdAndEmpresaId(5L, 7L)).thenReturn(Optional.of(producto));
        when(servicio.extraer(anyString(), any())).thenReturn(new ExtraccionService.ResultadoExtraccion());
        when(precioService.guardarPrecios(any(Producto.class), any(ExtraccionService.ResultadoExtraccion.class)))
            .thenThrow(new RuntimeException("falló al guardar"));

        var r = controller.analizar(new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), 5L);
        assertThat(r.getStatusCode().value()).isEqualTo(400);

        verify(cupo).reservar(7L, Herramienta.EXTRACCION);
        verify(cupo, never()).devolver(any());
    }

    @Test
    void siGeminiFallaPeroVisionDaDatosLaConsultaQuedaGastada() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        var parcial = new ExtraccionService.DetallesProducto();
        parcial.proveedorFallo = true;
        parcial.nombre = "Taladro";
        when(servicio.extraerDetallesProducto(anyList(), any(), any())).thenReturn(parcial);

        assertThat(controller.detallesProducto(
            List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", jpeg)))
            .getStatusCode().is2xxSuccessful()).isTrue();

        verify(cupo).reservar(7L, Herramienta.EXTRACCION);
        verify(cupo, never()).devolver(any());
    }

    @Test
    void siLaIaRespondeYHayProductoGuardaYPublica() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        Producto producto = new Producto();
        producto.setId(5L);
        when(companyScope.requireEmpresaId()).thenReturn(7L);
        when(productoRepo.findByIdAndEmpresaId(5L, 7L)).thenReturn(Optional.of(producto));
        var resultado = new ExtraccionService.ResultadoExtraccion();
        when(servicio.extraer(anyString(), any())).thenReturn(resultado);

        assertThat(controller.analizar(
            new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), 5L)
            .getStatusCode().is2xxSuccessful()).isTrue();

        verify(precioService).guardarPrecios(producto, resultado);
        verify(publicacionService).crearOActualizar(5L, null);
        verify(cupo).reservar(7L, Herramienta.EXTRACCION);
        verify(cupo, never()).devolver(any());
    }

    @Test
    void siElProveedorCaeNoSeTocanLosPreciosGuardados() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        Producto producto = new Producto();
        producto.setId(5L);
        when(companyScope.requireEmpresaId()).thenReturn(7L);
        when(productoRepo.findByIdAndEmpresaId(5L, 7L)).thenReturn(Optional.of(producto));
        var caido = new ExtraccionService.ResultadoExtraccion();
        caido.proveedorFallo = true;
        when(servicio.extraer(anyString(), any())).thenReturn(caido);

        assertThat(controller.analizar(
            new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), 5L)
            .getStatusCode().is2xxSuccessful()).isTrue();

        verify(precioService, never()).guardarPrecios(any(Producto.class), any(ExtraccionService.ResultadoExtraccion.class));
        verify(publicacionService, never()).crearOActualizar(any(), any());
        verify(cupo).devolver(7L);
    }

    @Test
    void siElSemáforoDeImagenEstaOcupadoNoReservaNiDevuelveCupo() throws Exception {
        byte[] jpeg = JpegConExifParaPruebas.jpeg(1200, 900);
        Semaphore semaforo = (Semaphore) ReflectionTestUtils.getField(
            StorageImageValidator.class, "DECODIFICACIONES");
        semaforo.acquire(StorageImageValidator.PERMISOS_DECODIFICACION);
        try {
            assertThat(controller.analizar(
                new MockMultipartFile("imagen", "f.jpg", "image/jpeg", jpeg), null)
                .getStatusCode().value()).isEqualTo(503);
            assertThat(controller.detallesProducto(
                List.of(new MockMultipartFile("imagenes", "f.jpg", "image/jpeg", jpeg)))
                .getStatusCode().value()).isEqualTo(503);
        } finally {
            semaforo.release(StorageImageValidator.PERMISOS_DECODIFICACION);
        }

        verify(cupo, never()).reservar(any(), any());
        verify(cupo, never()).devolver(any());
    }
}
