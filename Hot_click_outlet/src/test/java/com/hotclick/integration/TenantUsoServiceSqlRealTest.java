package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.ProductoImagen;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoImagenRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.tenant.TenantUsoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regresión H-35 / B-03: «Uso por negocio» (observabilidad) daba 500 porque {@link TenantUsoService} filtraba
 * {@code hot_click_producto_tb.estado = 1} y la columna real es {@code fk_id_estado}. Los tests existentes
 * ({@code TenantUsoServiceTest}) mockean el {@code JdbcTemplate} y nunca ejecutan el SQL: este lo ejecuta de verdad
 * contra el esquema que Hibernate arma desde las entidades (H2 en modo PostgreSQL), así que una columna inexistente
 * vuelve a romperlo.
 */
@DisplayName("[REGRESION H-35] TenantUsoService: el SQL real corre y cuenta solo productos activos")
class TenantUsoServiceSqlRealTest extends BaseIntegrationTest {

    @Autowired private TenantUsoService service;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private ProductoImagenRepository productoImagenRepository;

    private Empresa empresa;
    private Categoria categoria;
    private Bodega bodega;

    @BeforeEach
    void setUp() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Uso SQL real");
        e.setSlug("uso-sql-real-" + System.nanoTime());
        e.setCorreoEmpresa("uso-sql-" + System.nanoTime() + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);
        if (empresa.getId() == Constants.EMPRESA_PLATAFORMA_ID) {
            // El ranking excluye la empresa de plataforma (id 1): en una base recién creada hace falta otra.
            Empresa otra = new Empresa();
            otra.setNombreEmpresa("Uso SQL real 2");
            otra.setSlug("uso-sql-real2-" + System.nanoTime());
            otra.setCorreoEmpresa("uso-sql2-" + System.nanoTime() + "@test.cr");
            otra.setEstadoEmpresa("ACTIVO");
            otra.setFechaRegistro(LocalDateTime.now());
            empresa = empresaRepository.saveAndFlush(otra);
        }

        categoria = new Categoria();
        categoria.setNombreCategoria("Cat-Uso");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);

        bodega = new Bodega();
        bodega.setNombreBodega("Bodega Uso");
        bodega.setDireccionExacta("Calle Test Uso");
        bodega.setTelefono("00000007");
        bodega.setHorarioApertura(java.time.LocalTime.of(8, 0));
        bodega.setHorarioCierre(java.time.LocalTime.of(18, 0));
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(bodega);
    }

    @AfterEach
    void tearDown() {
        productoImagenRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Producto producto(String nombre, int estado, String imagenPrincipal) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(nombre + "-" + System.nanoTime());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(5);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(estado);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        p.setImagenPrincipalUrl(imagenPrincipal);
        return productoRepository.saveAndFlush(p);
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("detalle: ejecuta el SQL (sin 'column estado does not exist') y cuenta solo productos activos")
    void detalleCuentaSoloActivos() {
        Producto conImagen = producto("activo-con-imagen", Constants.ESTADO_ACTIVO, "https://cdn.test/a.jpg");
        producto("activo-sin-imagen", Constants.ESTADO_ACTIVO, null);
        Producto inactivo = producto("inactivo", Constants.ESTADO_INACTIVO, "https://cdn.test/b.jpg");

        ProductoImagen extra = new ProductoImagen();
        extra.setUrlImagen("https://cdn.test/a2.jpg");
        extra.setProducto(conImagen);
        productoImagenRepository.saveAndFlush(extra);
        ProductoImagen deInactivo = new ProductoImagen();
        deInactivo.setUrlImagen("https://cdn.test/b2.jpg");
        deInactivo.setProducto(inactivo);
        productoImagenRepository.saveAndFlush(deInactivo);

        Map<String, Object> out = service.detalle(empresa.getId(), 2026, 12);

        assertThat(out.get("empresaId")).isEqualTo(empresa.getId());
        assertThat(((Number) out.get("productos")).longValue()).isEqualTo(2L);
        // 1 imagen de galería del producto activo + 1 imagen principal distinta = 2 (el producto inactivo no suma)
        assertThat(((Number) out.get("imagenes")).longValue()).isEqualTo(2L);
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("ranking: ejecuta el SQL completo y la empresa aparece con sus productos activos")
    void rankingEjecutaYListaLaEmpresa() {
        producto("activo", Constants.ESTADO_ACTIVO, null);
        producto("inactivo", Constants.ESTADO_INACTIVO, null);

        Map<String, Object> out = service.ranking(2026, 12);

        List<Map<String, Object>> tenants = (List<Map<String, Object>>) out.get("tenants");
        Map<String, Object> fila = tenants.stream()
            .filter(t -> empresa.getId().equals(((Number) t.get("empresaId")).longValue()))
            .findFirst().orElseThrow();
        assertThat(((Number) fila.get("productos")).longValue()).isEqualTo(1L);
    }
}
