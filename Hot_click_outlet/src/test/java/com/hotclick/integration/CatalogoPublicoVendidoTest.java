package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Un producto vendido no sale en el feed de Google, en las ofertas ni en las recomendaciones públicas. */
@DisplayName("Catálogo público: lo vendido queda fuera de feed, ofertas y recomendaciones")
class CatalogoPublicoVendidoTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;

    private Categoria categoria;
    private Bodega bodega;
    private Empresa empresa;
    private Producto base;
    private Producto disponible;
    private Producto vendido;

    @BeforeEach
    void setUp() {
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat vendido");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        Empresa e = new Empresa();
        e.setNombreEmpresa("Vendidos");
        e.setSlug("vendidos-" + System.nanoTime());
        e.setCorreoEmpresa("vendidos@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa = empresaRepository.saveAndFlush(e);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega vendidos");
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);

        base = producto("Base", false);
        disponible = producto("Disponible", false);
        vendido = producto("Vendido", true);
    }

    @AfterEach
    void tearDown() {
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("feed de Google")
    void feed() throws Exception {
        mockMvc.perform(get("/api/public/feed/shopping.xml"))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString(
                "<g:id>" + disponible.getId() + "</g:id>")))
            .andExpect(content().string(not(org.hamcrest.Matchers.containsString(
                "<g:id>" + vendido.getId() + "</g:id>"))));
    }

    @Test
    @DisplayName("ofertas públicas")
    void ofertas() throws Exception {
        mockMvc.perform(get("/api/productos/en-oferta"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].id").value(hasItem(disponible.getId().intValue())))
            .andExpect(jsonPath("$.data[*].id").value(not(hasItem(vendido.getId().intValue()))));
    }

    @Test
    @DisplayName("recomendaciones de la ficha")
    void recomendaciones() throws Exception {
        mockMvc.perform(get("/api/productos/" + base.getId() + "/recomendaciones").param("limit", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].id").value(hasItem(disponible.getId().intValue())))
            .andExpect(jsonPath("$.data[*].id").value(not(hasItem(vendido.getId().intValue()))));
    }

    private Producto producto(String nombre, boolean yaVendido) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("VEND-" + System.nanoTime());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(6000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setEnOferta(true);
        p.setVendido(yaVendido);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        return productoRepository.saveAndFlush(p);
    }
}
