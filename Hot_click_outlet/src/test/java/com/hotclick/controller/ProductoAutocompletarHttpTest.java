package com.hotclick.controller;

import com.hotclick.config.GlobalExceptionHandler;
import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ClaudeProductoVisionService;
import com.hotclick.service.ClaudeProductoVisionService.AnalisisFallidoException;
import com.hotclick.service.producto.ProductoAutocompletarCuota;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A2: por HTTP, con el manejador global montado, los errores salen con su código (no 500). El cliente de IA va
 * simulado: nunca se llama a la API real.
 */
@DisplayName("POST /api/productos/autocompletar por HTTP: códigos de error")
class ProductoAutocompletarHttpTest {

    private final CompanyScope scope = mock(CompanyScope.class);
    private final ProductoAutocompletarCuota cuota = mock(ProductoAutocompletarCuota.class);
    private final ClaudeProductoVisionService vision = mock(ClaudeProductoVisionService.class);
    private final CategoriaRepository categorias = mock(CategoriaRepository.class);

    private MockMvc mvc(boolean habilitado) {
        return MockMvcBuilders
            .standaloneSetup(new ProductoAutocompletarController(scope, cuota, vision, categorias, habilitado))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @BeforeEach
    void preparar() {
        when(scope.requireEmpresaId()).thenReturn(7L);
        when(vision.estaConfigurada()).thenReturn(true);
        when(cuota.reservar(7L)).thenReturn(new ProductoAutocompletarCuota.Reserva("pa:7", LocalDate.of(2026, 12, 23)));
    }

    private static MockMultipartFile foto() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", out);
        return new MockMultipartFile("imagen", "foto.png", "image/png", out.toByteArray());
    }

    @Test
    @DisplayName("interruptor apagado: 404, no 500")
    void apagadoEs404() throws Exception {
        mvc(false).perform(multipart("/api/productos/autocompletar").file(foto()))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("precio inválido: 400")
    void precioInvalidoEs400() throws Exception {
        mvc(true).perform(multipart("/api/productos/autocompletar").file(foto()).param("precioVenta", "1E-500000000"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El precio de venta no es válido"));
    }

    @Test
    @DisplayName("cupo agotado: 429")
    void cupoAgotadoEs429() throws Exception {
        when(cuota.reservar(7L)).thenReturn(null);
        mvc(true).perform(multipart("/api/productos/autocompletar").file(foto())).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("el proveedor falla: 502")
    void proveedorFallaEs502() throws Exception {
        when(vision.analizar(any(), any(), any(), any())).thenThrow(new AnalisisFallidoException("x"));
        mvc(true).perform(multipart("/api/productos/autocompletar").file(foto())).andExpect(status().isBadGateway());
    }

    @Test
    @DisplayName("sin clave de Claude: 502")
    void sinClaveEs502() throws Exception {
        when(vision.estaConfigurada()).thenReturn(false);
        mvc(true).perform(multipart("/api/productos/autocompletar").file(foto())).andExpect(status().isBadGateway());
    }

    @Test
    @DisplayName("sin negocio en el token: 403 (ya tenía manejador propio)")
    void sinNegocioEs403() throws Exception {
        when(scope.requireEmpresaId()).thenThrow(new EmpresaRequeridaException());
        mvc(true).perform(multipart("/api/productos/autocompletar").file(foto())).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("200: la ficha sale con el contrato y sin la foto")
    void okEs200() throws Exception {
        when(categorias.findNombresActivosDeEmpresaOGlobales(any(), any(), any())).thenReturn(List.of("Hogar"));
        when(vision.analizar(any(), any(), any(), any())).thenReturn(new ClaudeProductoVisionService.Sugerencia(
            "Taza", "c", "l", "Hogar", List.of("regalar"), List.of("taza"), "alta"));
        mvc(true).perform(multipart("/api/productos/autocompletar").file(foto()).param("precioVenta", "2500"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value("Taza"));
    }
}
