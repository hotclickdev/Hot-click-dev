package com.hotclick.service.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.TenantService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Bulk de productos: dedupe, resultado por fila y aislamiento")
class ProductoBulkImportRobustoTest {

    private static final long EMPRESA = 7L;

    private ProductoRepository repo;
    private ProductoAltaService alta;
    private TenantService tenant;
    private ProductoAccessGuard guard;
    private BodegaTenantGuard bodegaGuard;
    private ProductoBulkOperationsService servicio;
    private final AtomicLong ids = new AtomicLong(100);

    @BeforeEach
    void preparar() {
        repo = mock(ProductoRepository.class);
        alta = mock(ProductoAltaService.class);
        tenant = mock(TenantService.class);
        guard = mock(ProductoAccessGuard.class);
        bodegaGuard = mock(BodegaTenantGuard.class);
        EmpresaRepository empresas = mock(EmpresaRepository.class);
        Empresa e = new Empresa();
        e.setId(EMPRESA);
        when(empresas.findById(EMPRESA)).thenReturn(Optional.of(e));
        when(guard.requireEmpresaId()).thenReturn(EMPRESA);
        when(repo.findClavesPorBarcodes(anyLong(), anyCollection())).thenReturn(List.of());
        when(repo.findClavesPorSkus(anyLong(), anyCollection())).thenReturn(List.of());
        servicio = new ProductoBulkOperationsService(repo, alta, mock(AuditoriaAdminRegistroService.class),
            tenant, empresas, guard, bodegaGuard,
            Validation.buildDefaultValidatorFactory().getValidator(), mock(ProductoCacheEvictor.class));
    }

    private static ProductoRequestDTO fila(String nombre, String sku, String barcode) {
        ProductoRequestDTO d = new ProductoRequestDTO();
        d.setNombreProducto(nombre);
        d.setPrecioCompra(100);
        d.setPrecioVenta(200);
        d.setSku(sku);
        d.setBarcode(barcode);
        return d;
    }

    private void altaOk() {
        when(alta.crearYPublicar(any(), any(), any())).thenAnswer(inv -> {
            Producto p = new Producto();
            p.setId(ids.incrementAndGet());
            p.setNombreProducto(((ProductoRequestDTO) inv.getArgument(0)).getNombreProducto());
            return new ProductoApprovalService.ProductoCreationResult("ok", p);
        });
    }

    private static ProductoRepository.ClaveProducto clave(long id, String sku, String barcode) {
        ProductoRepository.ClaveProducto c = mock(ProductoRepository.ClaveProducto.class);
        when(c.getId()).thenReturn(id);
        when(c.getSku()).thenReturn(sku);
        when(c.getBarcode()).thenReturn(barcode);
        return c;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> filas(ProductoBulkOperationsService.BulkImportResult r) {
        return (List<Map<String, Object>>) r.data().get("filas");
    }

    @Test
    @DisplayName("una fila inválida no aborta el lote y se reporta con su número")
    void filaMalaNoAbortaElLote() {
        altaOk();
        ProductoRequestDTO mala = fila("x", null, null); // nombre < 2 caracteres
        var r = servicio.importar(List.of(fila("Taza azul", null, null), mala, fila("Vaso verde", null, null)), "a@b.c");

        assertThat(r.data().get("ok")).isEqualTo(2);
        assertThat(r.data().get("errors")).isEqualTo(1);
        assertThat(filas(r).get(1)).containsEntry("estado", "ERROR").containsEntry("fila", 2);
        assertThat(filas(r).get(1).get("mensaje").toString()).contains("nombre");
        assertThat(filas(r).get(0)).containsEntry("estado", "CREADO");
    }

    @Test
    @DisplayName("error en el alta de una fila no detiene las siguientes")
    void errorDeAltaNoDetiene() {
        when(alta.crearYPublicar(any(), any(), any())).thenAnswer(inv -> {
            ProductoRequestDTO d = inv.getArgument(0);
            if ("Falla".equals(d.getNombreProducto())) throw new IllegalArgumentException("Categoría no encontrada");
            Producto p = new Producto();
            p.setId(ids.incrementAndGet());
            return new ProductoApprovalService.ProductoCreationResult("ok", p);
        });
        var r = servicio.importar(List.of(fila("Falla", null, null), fila("Bien", null, null)), "a@b.c");
        assertThat(r.data().get("ok")).isEqualTo(1);
        assertThat(r.data().get("errors")).isEqualTo(1);
        assertThat(filas(r).get(1)).containsEntry("estado", "CREADO");
    }

    @Test
    @DisplayName("reimportar: barcode o SKU ya existentes en el negocio se omiten sin crear ni modificar")
    void duplicadoExistenteSeOmite() {
        altaOk();
        var c1 = clave(1L, "E7-0001", "7501234");
        var c2 = clave(2L, "E7-0002", null);
        when(repo.findClavesPorBarcodes(eq(EMPRESA), anyCollection())).thenReturn(List.of(c1));
        when(repo.findClavesPorSkus(eq(EMPRESA), anyCollection())).thenReturn(List.of(c2));

        var r = servicio.importar(List.of(
            fila("Prod A", null, "7501-234"),      // barcode normalizado coincide
            fila("Prod B", "E7-0002", null),       // SKU coincide
            fila("Prod C", "NUEVO", "9990001")), "a@b.c");

        assertThat(r.data().get("ok")).isEqualTo(1);
        assertThat(r.data().get("omitidos")).isEqualTo(2);
        assertThat(filas(r).get(0)).containsEntry("estado", "DUPLICADO").containsEntry("productoId", 1L);
        assertThat(filas(r).get(1)).containsEntry("estado", "DUPLICADO").containsEntry("productoId", 2L);
        verify(alta, org.mockito.Mockito.times(1)).crearYPublicar(any(), any(), any());
        verify(tenant).verificarLimiteProductosBulk(EMPRESA, 1);
    }

    @Test
    @DisplayName("repetidos dentro del mismo lote: solo se crea el primero")
    void duplicadoEnElMismoLote() {
        altaOk();
        var r = servicio.importar(List.of(fila("Prod A", null, "123456"), fila("Prod A2", null, "123456"),
            fila("Prod B", "S1", null), fila("Prod B2", "S1", null)), "a@b.c");
        assertThat(r.data().get("ok")).isEqualTo(2);
        assertThat(r.data().get("omitidos")).isEqualTo(2);
        assertThat(filas(r).get(1)).containsEntry("estado", "DUPLICADO");
        assertThat(filas(r).get(3)).containsEntry("estado", "DUPLICADO");
    }

    @Test
    @DisplayName("las consultas de dedupe van siempre con la empresa de la sesión")
    @SuppressWarnings("unchecked")
    void dedupeFiltraPorEmpresaDeSesion() {
        altaOk();
        servicio.importar(List.of(fila("Prod A", "S1", "123456")), "a@b.c");
        ArgumentCaptor<Collection<String>> bc = ArgumentCaptor.forClass(Collection.class);
        verify(repo).findClavesPorBarcodes(eq(EMPRESA), bc.capture());
        verify(repo).findClavesPorSkus(eq(EMPRESA), anyCollection());
        assertThat(bc.getValue()).containsExactly("123456");
    }

    private static org.springframework.dao.DataIntegrityViolationException violacion(String sqlState, String restriccion) {
        var cve = new org.hibernate.exception.ConstraintViolationException("dup",
            new java.sql.SQLException("violacion " + restriccion, sqlState), restriccion);
        return new org.springframework.dao.DataIntegrityViolationException("x", cve);
    }

    @Test
    @DisplayName("B-1: 23505 en el índice de SKU o barcode por negocio es DUPLICADO")
    void carreraIndiceUnico() {
        when(alta.crearYPublicar(any(), any(), any()))
            .thenThrow(violacion("23505", "idx_producto_empresa_barcode"))
            .thenThrow(violacion("23505", "idx_producto_sku_empresa"));
        var r = servicio.importar(List.of(fila("Prod A", null, "123456"), fila("Prod B", null, "654321")), "a@b.c");
        assertThat(r.data().get("omitidos")).isEqualTo(2);
        assertThat(r.data().get("errors")).isEqualTo(0);
    }

    @Test
    @DisplayName("B-1: otra violación de integridad (otra restricción u otro SQLState) es ERROR con mensaje público")
    void otraViolacionEsError() {
        when(alta.crearYPublicar(any(), any(), any()))
            .thenThrow(violacion("23505", "uk_otra_cosa"))
            .thenThrow(violacion("23503", "idx_producto_sku_empresa"));
        var r = servicio.importar(List.of(fila("Prod A", null, "123456"), fila("Prod B", null, "654321")), "a@b.c");
        assertThat(r.data().get("errors")).isEqualTo(2);
        assertThat(r.data().get("omitidos")).isEqualTo(0);
        assertThat(filas(r).get(0).get("mensaje").toString()).doesNotContain("uk_otra_cosa").contains("conflicto");
    }

    @Test
    @DisplayName("B-2: la clave de dedupe usa la misma normalización que al guardar (sanea HTML y recorta a 50)")
    void barcodeSeComparaComoSeGuarda() {
        altaOk();
        var existente = clave(9L, null, "7501234");
        when(repo.findClavesPorBarcodes(eq(EMPRESA), anyCollection())).thenReturn(List.of(existente));
        var r = servicio.importar(List.of(fila("Prod A", null, "<b>7501-234</b>")), "a@b.c");
        assertThat(filas(r).get(0)).containsEntry("estado", "DUPLICADO").containsEntry("productoId", 9L);

        String largo = "1".repeat(60);
        assertThat(com.hotclick.utils.BarcodeNormalizer.paraGuardar(largo)).isEqualTo("1".repeat(50));
        assertThat(com.hotclick.utils.BarcodeNormalizer.paraGuardar("12-3")).isNull();
    }

    @Test
    @DisplayName("bodega ajena rechaza el lote completo sin crear nada (decisión de seguridad intacta)")
    void bodegaAjenaRechazaTodo() {
        when(bodegaGuard.exigirDeLaEmpresa(eq(99L), eq(EMPRESA)))
            .thenThrow(new com.hotclick.exception.RecursoNoEncontradoException("Bodega", 99L));
        ProductoRequestDTO d = fila("Prod A", null, null);
        d.setBodegaId(99L);
        assertThatThrownBy(() -> servicio.importar(List.of(fila("Prod B", null, null), d), "a@b.c"))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        verify(alta, never()).crearYPublicar(any(), any(), any());
    }

    @Test
    @DisplayName("tope de filas y lote vacío")
    void topes() {
        assertThatThrownBy(() -> servicio.importar(List.of(), "a@b.c")).isInstanceOf(IllegalArgumentException.class);
        List<ProductoRequestDTO> grande = java.util.Collections.nCopies(ProductoBulkOperationsService.MAX_FILAS + 1,
            fila("Prod A", null, null));
        assertThatThrownBy(() -> servicio.importar(grande, "a@b.c")).isInstanceOf(IllegalArgumentException.class);
        verify(tenant, never()).verificarLimiteProductosBulk(anyLong(), anyInt());
    }

    @Test
    @DisplayName("fila nula se reporta como error de esa fila")
    void filaNula() {
        altaOk();
        List<ProductoRequestDTO> lote = new java.util.ArrayList<>();
        lote.add(null);
        lote.add(fila("Ok", null, null));
        var r = servicio.importar(lote, "a@b.c");
        assertThat(r.data().get("ok")).isEqualTo(1);
        assertThat(filas(r).get(0)).containsEntry("estado", "ERROR");
    }
}
