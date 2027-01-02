package com.hotclick.controller;

import com.hotclick.dto.BlogEntradaDatos;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.BlogEntrada;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.service.TextModerationService;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Blog: entradas eliminadas ocultas y slugs únicos")
class BlogControllerTest {

    private final BlogEntradaRepository repo = mock(BlogEntradaRepository.class);
    private final InputSanitizer sanitizer = mock(InputSanitizer.class);
    private final TextModerationService moderacion = mock(TextModerationService.class);
    private final BlogController controller = new BlogController();

    BlogControllerTest() {
        ReflectionTestUtils.setField(controller, "repo", repo);
        ReflectionTestUtils.setField(controller, "sanitizer", sanitizer);
        ReflectionTestUtils.setField(controller, "textModerationService", moderacion);
        when(sanitizer.cleanWithLimit(anyString(), anyInt())).thenAnswer(i -> i.getArgument(0));
        when(sanitizer.cleanSlug(anyString())).thenAnswer(i -> i.getArgument(0));
        when(sanitizer.cleanRichText(anyString())).thenAnswer(i -> i.getArgument(0));
        when(moderacion.moderar(any(String[].class)))
            .thenReturn(new TextModerationService.ModerationResult(true, null));
        when(repo.save(any(BlogEntrada.class))).thenAnswer(i -> i.getArgument(0));
    }

    private BlogEntrada entrada(Long id, String slug, boolean publicado, int estado) {
        BlogEntrada e = new BlogEntrada();
        e.setId(id);
        e.setTitulo("Título");
        e.setSlug(slug);
        e.setPublicado(publicado);
        e.setEstado(estado);
        return e;
    }

    private BlogEntradaDatos datos(String titulo, String slug, Boolean publicado) {
        return new BlogEntradaDatos(titulo, slug, "Resumen", "Contenido", null, publicado);
    }

    @BeforeEach
    void sinDuplicados() {
        when(repo.existsBySlug(anyString())).thenReturn(false);
        when(repo.existsBySlugAndIdNot(anyString(), any())).thenReturn(false);
        when(repo.findBySlugAndEstado(anyString(), any())).thenReturn(Optional.empty());
        when(repo.findTop100ByEstadoOrderByFechaCreacionDesc(1)).thenReturn(List.of());
    }

    @Test
    void publicadaSeVe() {
        when(repo.findBySlugAndEstado("publicada", 1))
            .thenReturn(Optional.of(entrada(1L, "publicada", true, 1)));

        assertThat(controller.porSlug("publicada").getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void borradorNoSeVe() {
        when(repo.findBySlugAndEstado("borrador", 1)).thenReturn(Optional.empty());

        assertThat(controller.porSlug("borrador").getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void eliminadaNoSeVeNiApareceEnListas() {
        when(repo.findBySlugAndEstado("vieja", 1)).thenReturn(Optional.empty());
        when(repo.findTop100ByEstadoOrderByFechaCreacionDesc(1))
            .thenReturn(List.of(entrada(1L, "publicada", true, 1)));

        assertThat(controller.porSlug("vieja").getStatusCode().value()).isEqualTo(404);
        assertThat(controller.listarTodas().getStatusCode().value()).isEqualTo(200);

        verify(repo).findBySlugAndEstado("vieja", 1);
        verify(repo).findTop100ByEstadoOrderByFechaCreacionDesc(1);
    }

    @Test
    void eliminarDejaDePublicar() {
        BlogEntrada vieja = entrada(7L, "vieja", true, 1);
        when(repo.findById(7L)).thenReturn(Optional.of(vieja));

        controller.eliminar(7L);

        assertThat(vieja.getEstado()).isEqualTo(0);
    }

    @Test
    void slugRepetidoGeneradoAgregaSufijo() {
        when(repo.existsBySlug("mi-titulo")).thenReturn(true);
        when(repo.existsBySlug("mi-titulo-2")).thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.crear(datos("Mi Título", null, true)))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        ResponseEntity<ResponseDTO> r = controller.slugEnUso();
        BlogEntrada creada = (BlogEntrada) r.getBody().getData();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(creada.getSlug()).isEqualTo("mi-titulo-2");
    }

    @Test
    void slugRepetidoEscritoSeRechaza() {
        when(repo.existsBySlug("escrito")).thenReturn(true);

        ResponseEntity<ResponseDTO> r = controller.crear(datos("Mi Título", "escrito", true));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).contains("slug");
    }

    @Test
    void editarLaMismaEntradaMantieneSuSlug() {
        BlogEntrada propia = entrada(5L, "propia", true, 1);
        when(repo.findById(5L)).thenReturn(Optional.of(propia));
        when(repo.existsBySlugAndIdNot("propia", 5L)).thenReturn(false);

        ResponseEntity<ResponseDTO> r = controller.actualizar(5L, datos("Nuevo", "propia", null));
        BlogEntrada editada = (BlogEntrada) r.getBody().getData();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(editada.getSlug()).isEqualTo("propia");
    }

    @Test
    void editarOtraEntradaConSlugAjenoSeRechaza() {
        BlogEntrada e = entrada(5L, "propia", true, 1);
        when(repo.findById(5L)).thenReturn(Optional.of(e));
        when(repo.existsBySlugAndIdNot("ajeno", 5L)).thenReturn(true);

        ResponseEntity<ResponseDTO> r = controller.actualizar(5L, datos("Nuevo", "ajeno", null));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).contains("slug");
    }

    @Test
    void tituloVacioSeRechazaAlCrearYEditar() {
        when(repo.findById(5L)).thenReturn(Optional.of(entrada(5L, "propia", true, 1)));

        ResponseEntity<ResponseDTO> creacion = controller.crear(datos("   ", null, true));
        ResponseEntity<ResponseDTO> edicion = controller.actualizar(5L, datos(null, "propia", true));

        assertThat(creacion.getStatusCode().value()).isEqualTo(400);
        assertThat(creacion.getBody().getMessage()).contains("título");
        assertThat(edicion.getStatusCode().value()).isEqualTo(400);
        assertThat(edicion.getBody().getMessage()).contains("título");
    }

    @Test
    void publicadoNuloCreaFalseYEditaConserva() {
        when(repo.existsBySlug("sin-publicar")).thenReturn(false);
        BlogEntrada borrador = entrada(9L, "borrador", true, 1);
        borrador.setPublicado(false);
        when(repo.findById(9L)).thenReturn(Optional.of(borrador));

        ResponseEntity<ResponseDTO> creado = controller.crear(datos("Sin Publicar", "sin-publicar", null));
        ResponseEntity<ResponseDTO> editado = controller.actualizar(9L, datos("Nuevo", "borrador", null));

        assertThat(((BlogEntrada) creado.getBody().getData()).getPublicado()).isFalse();
        assertThat(((BlogEntrada) editado.getBody().getData()).getPublicado()).isFalse();
    }

    @Test
    void slugEscritoSeTruncaA220() {
        when(repo.existsBySlug(anyString())).thenReturn(false);

        ResponseEntity<ResponseDTO> r = controller.crear(datos("Título", "a".repeat(300), true));
        BlogEntrada creada = (BlogEntrada) r.getBody().getData();

        assertThat(creada.getSlug()).isEqualTo("a".repeat(220));
        assertThat(creada.getSlug().length()).isLessThanOrEqualTo(220);
    }

    @Test
    void slugGeneradoLargoSeTruncaA220() {
        String largo = "a".repeat(300);
        String truncado = "a".repeat(218) + "-2";
        // La consulta va con el slug ya truncado: ese es el que choca en la base.
        when(repo.existsBySlug(largo.substring(0, 220))).thenReturn(true);
        when(repo.existsBySlug(truncado)).thenReturn(false);

        ResponseEntity<ResponseDTO> r = controller.crear(datos("A".repeat(300), null, true));
        BlogEntrada creada = (BlogEntrada) r.getBody().getData();

        assertThat(creada.getSlug()).isEqualTo(truncado);
        assertThat(creada.getSlug().length()).isEqualTo(220);
    }

    @Test
    void slugInvalidoSeRechazaAlCrearYEditar() {
        when(sanitizer.cleanSlug("!!!")).thenReturn("");
        when(repo.findById(5L)).thenReturn(Optional.of(entrada(5L, "propia", true, 1)));

        ResponseEntity<ResponseDTO> creacion = controller.crear(datos("Mi Título", "!!!", true));
        ResponseEntity<ResponseDTO> edicion = controller.actualizar(5L, datos("Nuevo", "!!!", null));

        assertThat(creacion.getStatusCode().value()).isEqualTo(400);
        assertThat(creacion.getBody().getMessage()).contains("slug");
        assertThat(edicion.getStatusCode().value()).isEqualTo(400);
        assertThat(edicion.getBody().getMessage()).contains("slug");
    }

    @Test
    void slugDuplicadoAlGuardarDevuelve400() {
        when(repo.save(any(BlogEntrada.class)))
            .thenThrow(new org.springframework.dao.DataIntegrityViolationException("dup"));

        ResponseEntity<ResponseDTO> r = controller.crear(datos("Mi Título", null, true));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).contains("slug");
    }
}
