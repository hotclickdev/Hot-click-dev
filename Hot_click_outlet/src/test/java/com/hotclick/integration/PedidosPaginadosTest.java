package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.service.PedidoService;
import com.hotclick.service.pedido.PedidoDetailMapper;
import com.hotclick.utils.Constants;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** H-05: la lista de pedidos del negocio se pagina (page/size + total), sin N+1 y aislada por negocio. */
@org.springframework.test.context.TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@DisplayName("H-05 | pedidos paginados por negocio")
class PedidosPaginadosTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PedidoService pedidoService;
    @Autowired private EntityManagerFactory emf;

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        empresaRepository.findAll().forEach(e -> { e.setBodegaVentaOnline(null); empresaRepository.save(e); });
        bodegaRepository.deleteAll();
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Empresa negocio(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Tienda " + slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Bodega bodega(Empresa e) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega " + e.getSlug());
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000008");
        b.setProvincia("San José");
        b.setCanton("Escazú");
        b.setPermiteRetiroCliente(false);
        b.setAceptaEfectivo(true);
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(e);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto producto(Empresa e, Bodega b, Categoria c) {
        Producto p = new Producto();
        p.setNombreProducto("Prod " + e.getSlug());
        p.setSku("SKU-" + e.getSlug());
        p.setPrecioVenta(1000);
        p.setPrecioCompra(500);
        p.setStockActual(10);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(c);
        p.setEmpresa(e);
        p.setBodega(b);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private void pedidos(Empresa e, Bodega b, Producto prod, String prefijo, int n) {
        for (int i = 0; i < n; i++) {
            Pedido p = new Pedido();
            p.setNumeroPedido(prefijo + i);
            p.setFechaPedido(LocalDateTime.of(2026, 1, 1, 0, 0).plusMinutes(i));
            p.setSubtotal(1000); p.setTotalPedido(1000); p.setCostoTotalProductos(500); p.setUtilidadBruta(500);
            p.setMetodoPago("EFECTIVO"); p.setMetodoEnvio("DOMICILIO");
            p.setUsuarioFinal(testUser); p.setBodega(b); p.setEmpresa(e);
            PedidoItem it = new PedidoItem();
            it.setPedido(p); it.setProducto(prod); it.setCantidad(1);
            it.setPrecioUnitarioMomento(1000); it.setCostoUnitarioMomento(500);
            it.setSubtotalItem(1000); it.setUtilidadItem(500);
            p.getItems().add(it);
            pedidoRepository.saveAndFlush(p);
        }
    }

    private Empresa[] dosNegocios(int nA, int nB) {
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        c = categoriaRepository.saveAndFlush(c);
        Empresa a = negocio("pag-a"), b = negocio("pag-b");
        Bodega ba = bodega(a), bb = bodega(b);
        pedidos(a, ba, producto(a, ba, c), "A", nA);
        pedidos(b, bb, producto(b, bb, c), "B", nB);
        return new Empresa[]{a, b};
    }

    @Test
    @DisplayName("Página 0 y 1: tamaño pedido, total real, más recientes primero y solo del negocio")
    void paginaConTotalYAislada() {
        Empresa[] n = dosNegocios(25, 3);
        var p0 = pedidoService.paginaConDetalles(n[0].getId(), 0, 10);
        assertThat(p0.getTotalElements()).isEqualTo(25);
        assertThat(p0.getTotalPages()).isEqualTo(3);
        assertThat(p0.getContent()).hasSize(10);
        assertThat(p0.getContent().get(0)).containsEntry("numeroPedido", "A24");
        assertThat(p0.getContent()).allSatisfy(m -> assertThat((String) m.get("numeroPedido")).startsWith("A"));
        assertThat(((List<?>) p0.getContent().get(0).get("items"))).hasSize(1);
        var p2 = pedidoService.paginaConDetalles(n[0].getId(), 2, 10);
        assertThat(p2.getContent()).hasSize(5);
        assertThat(p2.getContent().get(4)).containsEntry("numeroPedido", "A0");
        assertThat(pedidoService.paginaConDetalles(n[1].getId(), 0, 10).getTotalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("Tope de size: pedir 100000 devuelve a lo sumo el máximo; size 0 o negativo se corrige")
    void topeDeSize() {
        Empresa[] n = dosNegocios(2, 0);
        assertThat(pedidoService.paginaConDetalles(n[0].getId(), 0, 100000).getSize())
            .isEqualTo(PedidoDetailMapper.MAX_PAGE_SIZE);
        assertThat(pedidoService.paginaConDetalles(n[0].getId(), -5, 0).getContent()).hasSize(1);
    }

    @Test
    @DisplayName("Sin page/size (compatibilidad): lista completa del negocio, más recientes primero")
    void sinPaginarDevuelveLoDeHoy() {
        Empresa[] n = dosNegocios(25, 3);
        List<Map<String, Object>> lista = pedidoService.listarTodosConDetallesByEmpresa(n[0].getId());
        assertThat(lista).hasSize(25);
        assertThat(lista.get(0)).containsEntry("numeroPedido", "A24");
        assertThat(pedidoService.listarTodosConDetallesByEmpresa(n[1].getId())).hasSize(3);
    }

    @Test
    @DisplayName("Sin N+1: cargar una página de 20 pedidos con items y productos usa un número fijo de consultas")
    void sinNMasUno() {
        Empresa[] n = dosNegocios(30, 0);
        SessionFactory sf = emf.unwrap(SessionFactory.class);
        sf.getStatistics().clear();
        pedidoService.paginaConDetalles(n[0].getId(), 0, 20);
        long consultas = sf.getStatistics().getPrepareStatementCount();
        assertThat(consultas).as("consultas SQL para 20 pedidos").isLessThanOrEqualTo(4);
    }
}
