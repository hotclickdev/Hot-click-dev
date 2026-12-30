package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.rag.service.VectorSearchService;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.publicchat.PublicChatProductSearch;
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

/** Los números de producto que manda el navegador no pueden sacar lo que el catálogo no muestra. */
@DisplayName("Asistentes de compra: un producto oculto no sale pidiéndolo por número")
class ChatProductoOcultoPorNumeroTest extends BaseIntegrationTest {

    @Autowired private PublicChatProductSearch chatSearch;
    @Autowired private VectorSearchService vectorSearch;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;

    private Empresa empresa;
    private Categoria categoria;
    private Bodega bodega;

    @BeforeEach
    void setUp() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Oculto SA");
        e.setSlug("oculto-sa");
        e.setCorreoEmpresa("oculto@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        Categoria c = new Categoria();
        c.setNombreCategoria("Oculto-Cat");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Oculto");
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);
    }

    @AfterEach
    void tearDown() {
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    void elChatSoloDevuelveLosVisiblesYSinVender() {
        Producto visible = producto("Visible", true, false);
        Producto oculto = producto("Oculto", false, false);
        Producto vendido = producto("Vendido", true, true);

        List<Map<String, Object>> filas = chatSearch.buscarPorIds(empresa.getId(), false,
            List.of(visible.getId(), oculto.getId(), vendido.getId()));

        assertThat(filas).extracting(f -> ((Number) f.get("id_producto")).longValue())
            .containsExactly(visible.getId());
    }

    @Test
    void laFichaDelAsistenteDeComprasTampocoMuestraUnOculto() {
        Producto visible = producto("Visible", true, false);
        Producto oculto = producto("Oculto", false, false);

        assertThat(vectorSearch.buscarPorId(empresa.getId(), visible.getId(), false)).hasSize(1);
        assertThat(vectorSearch.buscarPorId(empresa.getId(), oculto.getId(), false)).isEmpty();
    }

    private Producto producto(String nombre, boolean visible, boolean vendido) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("SKU-OC-" + nombre);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(5000);
        p.setStockActual(3);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(visible);
        p.setVendido(vendido);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
