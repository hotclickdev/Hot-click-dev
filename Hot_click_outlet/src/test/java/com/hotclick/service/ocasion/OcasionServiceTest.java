package com.hotclick.service.ocasion;

import com.hotclick.controller.OcasionesPublicController;
import com.hotclick.controller.AdminOcasionesController;
import com.hotclick.model.ProductoOcasion;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.dto.OcasionesProductoRequest;
import com.hotclick.model.Ocasion;
import com.hotclick.model.Producto;
import com.hotclick.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

class OcasionServiceTest {

    private final OcasionRepository ocasiones = mock(OcasionRepository.class);
    private final ProductoOcasionRepository relaciones = mock(ProductoOcasionRepository.class);
    private final ProductoRepository productos = mock(ProductoRepository.class);
    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);
    private OcasionService servicio;

    @BeforeEach
    void init() {
        servicio = new OcasionService(ocasiones, relaciones, productos);
    }

    private static Ocasion ocasion(long id, String slug) {
        Ocasion o = new Ocasion();
        o.setId(id); o.setSlug(slug); o.setNombreEs(slug); o.setNombreEn(slug); o.setNombrePt(slug);
        return o;
    }

    private Producto productoDe(long empresaId) {
        Producto p = mock(Producto.class);
        when(productos.findById(10L)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    @DisplayName("slug inexistente o inactivo: vacío (el controlador responde 404) sin consultar productos")
    void slugInexistente() {
        when(ocasiones.findBySlugAndActivoTrue("nada")).thenReturn(Optional.empty());
        assertThat(servicio.productos("nada", 0, 10)).isEmpty();
        assertThat(servicio.negocios("nada", 0, 10)).isEmpty();
        verifyNoInteractions(relaciones);

        var c = new OcasionesPublicController(servicio);
        assertThat(c.productos("nada", 0, 10).getStatusCode().value()).isEqualTo(404);
        assertThat(c.negocios("nada", 0, 10).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    @DisplayName("el tamaño de página se acota al máximo y la página negativa pasa a 0")
    void limites() {
        when(ocasiones.findBySlugAndActivoTrue("regalar")).thenReturn(Optional.of(ocasion(1, "regalar")));
        when(relaciones.productosPublicos(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        servicio.productos("  REGALAR ", -5, 100000);
        ArgumentCaptor<Pageable> cap = ArgumentCaptor.forClass(Pageable.class);
        verify(relaciones).productosPublicos(eq(1L), cap.capture());
        assertThat(cap.getValue().getPageSize()).isEqualTo(OcasionService.LIMITE_MAXIMO);
        assertThat(cap.getValue().getPageNumber()).isZero();
    }

    @Test
    @DisplayName("la consulta pública exige negocio aprobado y visible, producto visible y con stock")
    void soloPublicos() {
        assertThat(ProductoOcasionRepository.PUBLICO)
            .contains("p.visible_catalogo = TRUE", "p.stock_actual > 0", "p.vendido = FALSE",
                "e.estado_empresa = 'ACTIVO'", "e.visibilidad_publica = TRUE", "e.es_prueba = FALSE",
                "REQUIERE_MEMBRESIA");
    }

    @Test
    @DisplayName("más de 3, repetidas o desconocidas se rechazan sin escribir")
    void validaciones() {
        productoDe(1L);
        assertThatThrownBy(() -> servicio.fijarComoAdmin(10L, List.of("a", "b", "c", "d"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.fijarComoAdmin(10L, List.of("regalar", "REGALAR"))).isInstanceOf(IllegalArgumentException.class);
        when(ocasiones.findBySlugInAndActivoTrue(anyCollection())).thenReturn(List.of());
        assertThatThrownBy(() -> servicio.fijarComoAdmin(10L, List.of("inventada"))).isInstanceOf(IllegalArgumentException.class);
        verify(relaciones, never()).saveAll(anyCollection());
        var r = new AdminOcasionesController(servicio, auditoria).fijar(10L, new OcasionesProductoRequest(List.of("a", "b", "c", "d")));
        assertThat(r.getStatusCode().value()).isEqualTo(400);
    }

    @Test
    @DisplayName("fija hasta 3 ocasiones con un solo saveAll (sin guardar dentro de bucles)")
    void fijaEnLote() {
        productoDe(1L);
        when(ocasiones.findBySlugInAndActivoTrue(anyCollection()))
            .thenReturn(List.of(ocasion(1, "regalar"), ocasion(2, "fiesta")));
        when(relaciones.slugsDeProducto(10L)).thenReturn(List.of("regalar", "fiesta"));

        assertThat(servicio.fijarComoAdmin(10L, List.of("regalar", "fiesta"))).containsExactly("regalar", "fiesta");
                verify(relaciones).borrarDeProducto(10L);
        verify(relaciones, times(1)).saveAll(anyCollection());
        verify(relaciones, never()).save(any());
    }

    @Test
    @DisplayName("lista vacía quita las ocasiones")
    void quitar() {
        productoDe(1L);
        servicio.fijarComoAdmin(10L, List.of());
        verify(relaciones).borrarDeProducto(10L);
        verify(ocasiones, never()).findBySlugInAndActivoTrue(anyCollection());
    }

    @Test
    @DisplayName("producto inexistente: 404 en el controlador admin y nada se escribe")
    void productoInexistente() {
        when(productos.findById(10L)).thenReturn(Optional.empty());
        var r = new AdminOcasionesController(servicio, auditoria)
            .fijar(10L, new OcasionesProductoRequest(List.of("regalar")));
        assertThat(r.getStatusCode().value()).isEqualTo(404);
        verify(relaciones, never()).saveAll(anyCollection());
    }

    @Test
    @DisplayName("IA: agrega solo activas, respeta el cupo de 3 y no duplica (idempotente)")
    void asignarIa() {
        when(relaciones.deProducto(10L)).thenReturn(List.of(new ProductoOcasion(10L, 1L, ProductoOcasion.ORIGEN_MANUAL)));
        when(ocasiones.findBySlugInAndActivoTrue(anyCollection()))
            .thenReturn(List.of(ocasion(1, "regalar"), ocasion(2, "fiesta"), ocasion(3, "hogar"), ocasion(4, "antojo")));
        when(relaciones.slugsDeProducto(10L)).thenReturn(List.of("regalar", "fiesta", "hogar"));

        servicio.asignarOcasionesIa(10L, List.of("regalar", "fiesta", "hogar", "antojo", "inventada"));

        @SuppressWarnings("unchecked") ArgumentCaptor<List<ProductoOcasion>> cap = ArgumentCaptor.forClass(List.class);
        verify(relaciones).saveAll(cap.capture());
        assertThat(cap.getValue()).extracting(ProductoOcasion::getOcasionId).containsExactly(2L, 3L);
        assertThat(cap.getValue()).allMatch(po -> ProductoOcasion.ORIGEN_IA.equals(po.getOrigen()));
        verify(relaciones, never()).borrarDeProducto(any());
    }

    @Test
    @DisplayName("IA: con 3 ya asignadas o sin sugerencias no escribe nada")
    void asignarIaSinCupo() {
        when(relaciones.deProducto(10L)).thenReturn(List.of(
            new ProductoOcasion(10L, 1L, "IA"), new ProductoOcasion(10L, 2L, "IA"), new ProductoOcasion(10L, 3L, "MANUAL")));
        servicio.asignarOcasionesIa(10L, List.of("antojo"));
        servicio.asignarOcasionesIa(10L, List.of());
        verify(relaciones, never()).saveAll(anyCollection());
        verify(ocasiones, never()).findBySlugInAndActivoTrue(anyCollection());
    }
}
