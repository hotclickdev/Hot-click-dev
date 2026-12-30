package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA 2026-11-30 (B1): destacados, carrusel y en-oferta devolvían {@code empresaNombre=null}
 * y el front mostraba "HotClick" como vendedor de productos de otros negocios.
 * Todas las listas públicas deben traer el nombre y el slug de la tienda, como {@code /api/productos}.
 */
@DisplayName("Catálogo público: cada producto trae el nombre de su tienda")
class CatalogoNombreTiendaTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private ProductoRepository  productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository    bodegaRepository;
    @Autowired private org.springframework.cache.CacheManager cacheManager;

    private Categoria categoria;

    @BeforeEach
    void setUp() {
        var cache = cacheManager.getCache("productos-publicos");
        if (cache != null) cache.clear();
        categoria = obtenerOCrearCategoria();
    }

    @AfterEach
    void tearDown() {
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
        var cache = cacheManager.getCache("productos-publicos");
        if (cache != null) cache.clear();
    }

    @Test
    @DisplayName("destacados, carrusel y en-oferta traen empresaNombre y empresaSlug")
    void listasPublicas_traenNombreDeLaTienda() throws Exception {
        // El id 1 es el de la tienda principal (sin nombre de tienda). Si este fuera el primer negocio de la JVM,
        // lo recibiría la cafetería y la prueba dependería del orden de las clases: el relleno ocupa ese id antes.
        crearEmpresa("Relleno id principal", "relleno-id-principal", "relleno-id-principal@test.cr");
        Empresa cafe = crearEmpresa("Cafe Altura Prueba", "cafe-altura-prueba", "cafe-altura@test.cr");
        Producto p = crearProducto("Cafe en grano QA", "SKU-NT-1", cafe);
        p.setDestacado(true);
        p.setEnCarrusel(true);
        p.setEnOferta(true);
        p.setPorcentajeDescuento(10);
        p.setPrecioOferta(9000);
        productoRepository.saveAndFlush(p);

        String filtro = "$.data[?(@.nombreProducto == 'Cafe en grano QA')]";
        for (String ruta : new String[] {"/api/productos/destacados", "/api/productos/carrusel", "/api/productos/en-oferta"}) {
            mockMvc.perform(get(ruta))
                .andExpect(status().isOk())
                .andExpect(jsonPath(filtro + ".empresaId").value(cafe.getId().intValue()))
                .andExpect(jsonPath(filtro + ".empresaNombre").value("Cafe Altura Prueba"))
                .andExpect(jsonPath(filtro + ".empresaSlug").value("cafe-altura-prueba"));
        }
    }

    private Empresa crearEmpresa(String nombre, String slug, String correo) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(correo);
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Producto crearProducto(String nombre, String sku, Empresa empresa) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(sku);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(6000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(crearBodega("Bodega " + sku, empresa));
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private Bodega crearBodega(String nombre, Empresa empresa) {
        Bodega b = new Bodega();
        b.setNombreBodega(nombre);
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Categoria obtenerOCrearCategoria() {
        return categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("Test-Cat-Nombre-Tienda");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
    }
}
