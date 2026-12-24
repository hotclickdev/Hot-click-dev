package com.hotclick.controller;

import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ClaudeProductoVisionService;
import com.hotclick.service.ClaudeProductoVisionService.AnalisisFallidoException;
import com.hotclick.service.ClaudeProductoVisionService.Sugerencia;
import com.hotclick.service.producto.ProductoAutocompletarCuota;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Sin red ni base: el servicio de visión, la cuota y los repositorios van simulados. */
@DisplayName("POST /api/productos/autocompletar")
class ProductoAutocompletarControllerTest {

    private final CompanyScope scope = mock(CompanyScope.class);
    private final ProductoAutocompletarCuota cuota = mock(ProductoAutocompletarCuota.class);
    private final ClaudeProductoVisionService vision = mock(ClaudeProductoVisionService.class);
    private final CategoriaRepository categorias = mock(CategoriaRepository.class);
    private final ProductoAutocompletarCuota.Reserva reserva =
        new ProductoAutocompletarCuota.Reserva("pa:7", LocalDate.of(2026, 12, 23));
    private ProductoAutocompletarController controlador;

    @BeforeEach
    void preparar() {
        controlador = nuevo(true);
        when(scope.requireEmpresaId()).thenReturn(7L);
        when(vision.estaConfigurada()).thenReturn(true);
        when(cuota.reservar(7L)).thenReturn(reserva);
        when(categorias.findNombresActivosDeEmpresaOGlobales(eq(7L), eq(Constants.ESTADO_ACTIVO), any(Pageable.class)))
            .thenReturn(List.of("Hogar y cocina"));
    }

    private ProductoAutocompletarController nuevo(boolean habilitado) {
        return new ProductoAutocompletarController(scope, cuota, vision, categorias, habilitado);
    }

    private static MultipartFile foto(String tipo) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", out);
        return new MockMultipartFile("imagen", "foto.png", tipo, out.toByteArray());
    }

    private static Sugerencia ficha() {
        return new Sugerencia("Taza azul", "Corta", "Larga", "Hogar y cocina", List.of("regalar"), List.of("taza"), "alta");
    }

    private static HttpStatus estado(Throwable t) {
        return HttpStatus.valueOf(((ResponseStatusException) t).getStatusCode().value());
    }

    @Test
    @DisplayName("200: devuelve exactamente los campos del contrato, con las categorías del negocio del token")
    void ok() throws Exception {
        when(vision.analizar(any(), eq(7L), eq(new BigDecimal("12500")), anyList())).thenReturn(ficha());
        var r = controlador.autocompletar(foto("image/png"), "12500");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).containsOnlyKeys("nombre", "descripcionCorta", "descripcionLarga", "categoriaSugerida",
            "ocasionesSugeridas", "etiquetas", "confianza");
        verify(vision).analizar(any(), eq(7L), eq(new BigDecimal("12500")), eq(List.of("Hogar y cocina")));
        verify(cuota, never()).devolver(any());
    }

    @Test
    @DisplayName("interruptor apagado: 404 antes de leer nada, sin tocar cupo ni modelo")
    void interruptorApagado() throws Exception {
        assertThatThrownBy(() -> nuevo(false).autocompletar(foto("image/png"), null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(vision, cuota, categorias);
    }

    @Test
    @DisplayName("rol equivocado: el método exige ADMIN/EMPRENDEDOR y sin negocio en el token es 403 sin gastar nada")
    void rolEquivocado() throws Exception {
        PreAuthorize pre = ProductoAutocompletarController.class
            .getMethod("autocompletar", MultipartFile.class, String.class).getAnnotation(PreAuthorize.class);
        assertThat(pre).isNotNull();
        assertThat(pre.value()).isEqualTo("hasAnyRole('ADMIN','EMPRENDEDOR')");

        when(scope.requireEmpresaId()).thenThrow(new EmpresaRequeridaException());
        assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), null))
            .isInstanceOf(EmpresaRequeridaException.class);
        verifyNoInteractions(vision, cuota, categorias);
    }

    @Test
    @DisplayName("tenant ajeno: el negocio y las categorías salen solo del token; no hay parámetro de empresa")
    void tenantAjeno() throws Exception {
        var metodo = ProductoAutocompletarController.class.getMethod("autocompletar", MultipartFile.class, String.class);
        assertThat(metodo.getParameterCount()).isEqualTo(2);

        when(scope.requireEmpresaId()).thenReturn(99L);
        when(cuota.reservar(99L)).thenReturn(new ProductoAutocompletarCuota.Reserva("pa:99", LocalDate.now()));
        when(categorias.findNombresActivosDeEmpresaOGlobales(eq(99L), eq(Constants.ESTADO_ACTIVO), any(Pageable.class))).thenReturn(List.of());
        when(vision.analizar(any(), eq(99L), isNull(), anyList())).thenReturn(ficha());
        controlador.autocompletar(foto("image/png"), null);
        verify(cuota).reservar(99L);
        verify(cuota, never()).reservar(7L);
        verify(categorias, never()).findNombresActivosDeEmpresaOGlobales(eq(7L), any(), any());
    }

    @Test
    @DisplayName("429: cupo diario agotado, sin llamar al modelo")
    void cupoAgotado() throws Exception {
        when(cuota.reservar(7L)).thenReturn(null);
        assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verify(vision, never()).analizar(any(), any(), any(), any());
    }

    @Test
    @DisplayName("502: el análisis falla y el cupo se devuelve")
    void falloDelAnalisis() throws Exception {
        when(vision.analizar(any(), any(), any(), any())).thenThrow(new AnalisisFallidoException("x"));
        assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(cuota).devolver(reserva);
    }

    @Test
    @DisplayName("502 sin gastar cupo si Claude no está configurado")
    void sinConfigurar() throws Exception {
        when(vision.estaConfigurada()).thenReturn(false);
        assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(cuota, never()).reservar(any());
    }

    @Test
    @DisplayName("400: imagen vacía, formato no permitido, contenido que no es imagen, foto ilegible y precio inválido; nada gasta cupo")
    void imagenesYPreciosInvalidos() throws Exception {
        var vacia = new MockMultipartFile("imagen", "a.png", "image/png", new byte[0]);
        var pdf = new MockMultipartFile("imagen", "a.pdf", "application/pdf", new byte[] {1, 2, 3});
        var falsa = new MockMultipartFile("imagen", "a.png", "image/png", "no soy una imagen".getBytes());
        for (MultipartFile f : List.of(vacia, pdf, falsa)) {
            assertThatThrownBy(() -> controlador.autocompletar(f, null))
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        for (String precio : List.of("abc", "-5", "99999999999999", "1E-500000000", "0E-500000000", "1e3", "1,5", "0x10", "12.345", ".5", "+5", "1000000000")) {
            assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), precio))
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        var grande = new MockMultipartFile("imagen", "a.png", "image/png", new byte[(int) ProductoAutocompletarController.MAX_BYTES + 1]);
        assertThatThrownBy(() -> controlador.autocompletar(grande, null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        when(vision.analizar(any(), any(), any(), any())).thenThrow(new IllegalArgumentException("ilegible"));
        assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(cuota).devolver(reserva);
        verify(cuota, org.mockito.Mockito.times(1)).reservar(any());
    }

    @Test
    @DisplayName("el cuerpo de la respuesta no trae la foto ni datos fuera del contrato")
    void respuestaSinExtras() throws Exception {
        when(vision.analizar(any(), any(), any(), any())).thenReturn(ficha());
        Map<String, Object> cuerpo = controlador.autocompletar(foto("image/png"), null).getBody();
        assertThat(cuerpo).hasSize(7);
    }

    @Test
    @DisplayName("A1: un precio con exponente o con miles de cifras se rechaza por su texto, sin convertirlo")
    void precioMalicioso() throws Exception {
        String decimales = "0." + "1".repeat(10_000);
        for (String precio : List.of("1E-500000000", "0E-500000000", decimales, "9".repeat(5_000_000))) {
            assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), precio))
                .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        verifyNoInteractions(vision, cuota);
    }

    @Test
    @DisplayName("A1: los precios normales (enteros o con hasta dos decimales) pasan")
    void preciosValidos() throws Exception {
        when(vision.analizar(any(), any(), any(), any())).thenReturn(ficha());
        for (String precio : List.of("0", "1500", " 12500 ", "1500.5", "1500.50", "999999999")) {
            assertThat(controlador.autocompletar(foto("image/png"), precio).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
    }

    @Test
    @DisplayName("M1: si Anthropic respondió y cobró (rechazo, fuera del esquema) el cupo no se devuelve")
    void falloCobradoConservaElCupo() throws Exception {
        when(vision.analizar(any(), any(), any(), any())).thenThrow(new AnalisisFallidoException("fuera del esquema", true));
        assertThatThrownBy(() -> controlador.autocompletar(foto("image/png"), null))
            .satisfies(e -> assertThat(estado(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(cuota, never()).devolver(any());
    }

    @Test
    @DisplayName("B4: las categorías se piden con tope y solo los nombres")
    void categoriasConTope() throws Exception {
        when(vision.analizar(any(), any(), any(), any())).thenReturn(ficha());
        controlador.autocompletar(foto("image/png"), null);
        org.mockito.ArgumentCaptor<Pageable> p = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(categorias).findNombresActivosDeEmpresaOGlobales(eq(7L), eq(Constants.ESTADO_ACTIVO), p.capture());
        assertThat(p.getValue().getPageSize()).isEqualTo(ClaudeProductoVisionService.MAX_CATEGORIAS_EN_PROMPT);
        verify(categorias, never()).findByEmpresaIdOrNoEmpresaAndEstado(any(), any());
    }
}
