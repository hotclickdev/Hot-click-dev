package com.hotclick.service.ocasion;

import com.hotclick.controller.OcasionesPublicController;
import com.hotclick.controller.AdminOcasionesController;
import com.hotclick.model.ProductoOcasion;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.dto.OcasionesProductoRequest;
import com.hotclick.model.Empresa;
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

    /** Producto 10 con bloqueo de fila (findByIdForUpdate) y, si se pide, de un negocio. */
    private Producto productoDe(long empresaId) {
        Producto p = mock(Producto.class);
        Empresa e = mock(Empresa.class);
        when(e.getId()).thenReturn(empresaId);
        when(p.getEmpresa()).thenReturn(e);
        when(productos.findByIdForUpdate(10L)).thenReturn(Optional.of(p));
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
                "REQUIERE_MEMBRESIA", "e.tienda_pausada = FALSE");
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

        var cambio = servicio.fijarComoAdmin(10L, List.of("regalar", "fiesta"));
        assertThat(cambio.despues()).containsExactly("regalar", "fiesta");
        assertThat(cambio.empresaId()).isEqualTo(1L);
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
        when(productos.findByIdForUpdate(10L)).thenReturn(Optional.empty());
        var r = new AdminOcasionesController(servicio, auditoria)
            .fijar(10L, new OcasionesProductoRequest(List.of("regalar")));
        assertThat(r.getStatusCode().value()).isEqualTo(404);
        verify(relaciones, never()).saveAll(anyCollection());
    }

    @Test
    @DisplayName("IA: agrega solo activas, respeta el cupo de 3 y no duplica (idempotente)")
    void asignarIa() {
        productoDe(1L);
        when(relaciones.activasDeProducto(10L)).thenReturn(List.of(new ProductoOcasion(10L, 1L, ProductoOcasion.ORIGEN_MANUAL)));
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
        productoDe(1L);
        when(relaciones.activasDeProducto(10L)).thenReturn(List.of(
            new ProductoOcasion(10L, 1L, "IA"), new ProductoOcasion(10L, 2L, "IA"), new ProductoOcasion(10L, 3L, "MANUAL")));
        servicio.asignarOcasionesIa(10L, List.of("antojo"));
        servicio.asignarOcasionesIa(10L, List.of());
        verify(relaciones, never()).saveAll(anyCollection());
        verify(ocasiones, never()).findBySlugInAndActivoTrue(anyCollection());
    }

    @Test
    @DisplayName("B1: una ocasión desactivada no ocupa cupo de la IA (solo cuentan las activas)")
    void iaCuentaSoloActivas() {
        productoDe(1L);
        // 1 activa asignada; la desactivada ya no sale de activasDeProducto, así que quedan 2 de cupo.
        when(relaciones.activasDeProducto(10L)).thenReturn(List.of(new ProductoOcasion(10L, 1L, "MANUAL")));
        when(ocasiones.findBySlugInAndActivoTrue(anyCollection()))
            .thenReturn(List.of(ocasion(2, "fiesta"), ocasion(3, "hogar"), ocasion(4, "antojo")));
        servicio.asignarOcasionesIa(10L, List.of("fiesta", "hogar", "antojo"));
        @SuppressWarnings("unchecked") ArgumentCaptor<List<ProductoOcasion>> cap = ArgumentCaptor.forClass(List.class);
        verify(relaciones).saveAll(cap.capture());
        assertThat(cap.getValue()).extracting(ProductoOcasion::getOcasionId).containsExactly(2L, 3L);
    }

    @Test
    @DisplayName("B1: las consultas de ocasiones del producto solo traen activas")
    void consultasSoloActivas() throws Exception {
        var q1 = ProductoOcasionRepository.class.getMethod("slugsDeProducto", Long.class)
            .getAnnotation(org.springframework.data.jpa.repository.Query.class).value();
        var q2 = ProductoOcasionRepository.class.getMethod("activasDeProducto", Long.class)
            .getAnnotation(org.springframework.data.jpa.repository.Query.class).value();
        assertThat(q1).contains("o.activo = TRUE");
        assertThat(q2).contains("o.activo = TRUE");
    }

    @Test
    @DisplayName("M3: fijar toma el bloqueo de la fila del producto y lo marca como revisado, aun con lista vacía")
    void fijarBloqueaYMarcaRevisado() {
        Producto p = productoDe(7L);
        servicio.fijarComoAdmin(10L, List.of());
        verify(productos).findByIdForUpdate(10L);
        verify(p).setOcasionesRevisadas(true);
        verify(relaciones, never()).saveAll(argThat(l -> !((java.util.Collection<?>) l).isEmpty()));
    }

    @Test
    @DisplayName("M3: la IA toma el bloqueo, no pisa un producto revisado por el administrador y no valida de más")
    void iaRespetaRevisadoYBloquea() {
        Producto p = productoDe(7L);
        when(p.isOcasionesRevisadas()).thenReturn(true);
        servicio.asignarOcasionesIa(10L, List.of("regalar"));
        verify(productos).findByIdForUpdate(10L);
        verify(relaciones, never()).saveAll(anyCollection());
        verify(ocasiones, never()).findBySlugInAndActivoTrue(anyCollection());
    }

    @Test
    @DisplayName("M3: la IA con producto inexistente falla con 'no encontrado', no con la clave foránea")
    void iaProductoInexistente() {
        when(productos.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.asignarOcasionesIa(99L, List.of("regalar")))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        verify(relaciones, never()).saveAll(anyCollection());
    }

    @Test
    @DisplayName("B2: la auditoría guarda antes -> después y el negocio, y no depende de la transacción")
    void auditoriaConContexto() {
        productoDe(7L);
        when(relaciones.slugsDeProducto(10L)).thenReturn(List.of("regalar"));
        when(ocasiones.findBySlugInAndActivoTrue(anyCollection())).thenReturn(List.of(ocasion(1, "regalar")));
        new AdminOcasionesController(servicio, auditoria)
            .fijar(10L, new OcasionesProductoRequest(List.of("regalar")));
        verify(auditoria).registrarAccionAdmin(eq("PRODUCTO_OCASIONES"), eq("PRODUCTO"), eq(10L), eq(7L),
            eq("Ocasiones: [regalar] -> [regalar]"));
        verify(auditoria, never()).registrar(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("B3: alta con slug repetido (también si otra alta ganó la carrera) responde 409")
    void altaDuplicada409() {
        var req = new com.hotclick.dto.OcasionAdminRequest("nueva", "a", "b", "c", null, null, null);
        when(ocasiones.existsBySlug("nueva")).thenReturn(true);
        var c = new AdminOcasionesController(servicio, auditoria);
        assertThat(c.crear(req).getStatusCode().value()).isEqualTo(409);

        when(ocasiones.existsBySlug("nueva")).thenReturn(false);
        when(ocasiones.save(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("uq_ocasion_slug"));
        assertThat(c.crear(req).getStatusCode().value()).isEqualTo(409);
        verify(auditoria, never()).registrarAccionAdmin(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("B4: productos y negocios responden con caché pública de 60 s; el 404 sin caché")
    void cacheDeVitrina() {
        when(ocasiones.findBySlugAndActivoTrue("regalar")).thenReturn(Optional.of(ocasion(1, "regalar")));
        when(relaciones.productosPublicos(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        when(relaciones.negociosPublicos(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        var c = new OcasionesPublicController(servicio);
        assertThat(c.productos("regalar", 0, 10).getHeaders().getCacheControl()).contains("max-age=60", "public");
        assertThat(c.negocios("regalar", 0, 10).getHeaders().getCacheControl()).contains("max-age=60", "public");
        assertThat(c.productos("nada", 0, 10).getHeaders().getCacheControl()).isNull();
    }

    @Test
    @DisplayName("M2: el precio publicado usa la oferta vigente y los «a cotizar» salen sin precio")
    void precioConOfertaYCotizar() {
        when(ocasiones.findBySlugAndActivoTrue("regalar")).thenReturn(Optional.of(ocasion(1, "regalar")));
        OcasionProductoFila oferta = fila(1L, 8000, 10000, false);
        OcasionProductoFila cotizar = fila(2L, null, null, true);
        OcasionProductoFila normal = fila(3L, 5000, null, false);
        when(relaciones.productosPublicos(eq(1L), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(oferta, cotizar, normal)));
        var dto = servicio.productos("regalar", 0, 10).orElseThrow().getContent();
        assertThat(dto.get(0).precio()).isEqualTo(8000);
        assertThat(dto.get(0).precioAnterior()).isEqualTo(10000);
        assertThat(dto.get(1).aCotizar()).isTrue();
        assertThat(dto.get(1).precio()).isNull();
        assertThat(dto.get(2).precioAnterior()).isNull();
        assertThat(dto.get(2).aCotizar()).isFalse();
        assertThat(ProductoOcasionRepository.OFERTA_VIGENTE).contains("p.precio_oferta < p.precio_venta", "p.en_oferta = TRUE");
    }

    private static OcasionProductoFila fila(Long id, Integer precio, Integer anterior, boolean cotizar) {
        OcasionProductoFila f = mock(OcasionProductoFila.class);
        when(f.getId()).thenReturn(id);
        when(f.getPrecio()).thenReturn(precio);
        when(f.getPrecioAnterior()).thenReturn(anterior);
        when(f.getCotizar()).thenReturn(cotizar);
        return f;
    }
}
