package com.hotclick.integration;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.service.ProductoService;
import com.hotclick.service.StockService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A3 - Editar un producto no puede pisar el stock vendido, y el alta deja movimiento de apertura.
 *   EDIT-01  editar con stock viejo del formulario tras una venta: el stock vigente se conserva
 *   EDIT-02  carrera editar vs vender (varios hilos): stock final = inicial - ventas exitosas
 *   EDIT-03  alta con stock inicial: movimiento ENTRADA_INICIAL cuadrado con el stock
 *   EDIT-04  alta sin stock: no genera movimiento
 */
@DisplayName("[A3] Edicion de producto vs stock (kardex)")
class StockEdicionProductoTest extends BaseIntegrationTest {

    @Autowired private StockService stockService;
    @Autowired private ProductoService productoService;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private MovimientoStockRepository movimientoRepository;
    @Autowired private PlatformTransactionManager txManager;

    private TransactionTemplate tx;
    private Empresa empresa;
    private Bodega bodega;
    private Categoria categoria;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(txManager);
        empresa = new Empresa();
        empresa.setNombreEmpresa("Stock Edit Inc");
        empresa.setSlug("stock-edit-" + System.nanoTime());
        empresa.setCorreoEmpresa("edit" + System.nanoTime() + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(empresa);

        categoria = new Categoria();
        categoria.setNombreCategoria("Cat-Edit");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);

        bodega = new Bodega();
        bodega.setNombreBodega("Bodega Edit");
        bodega.setDireccionExacta("Calle Test Edit");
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
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("EDIT-01 | editar con el stock viejo del formulario no revierte una venta confirmada")
    void editarConStockViejoNoPisaVenta() {
        Producto p = crearProductoBase("Edit01", 10);
        venderUno(p.getId());

        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setNombreProducto("Edit01 renombrado");
        dto.setPrecioVenta(12345);
        dto.setStockActual(10); // el formulario se abrio antes de la venta
        productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo());

        Producto despues = productoRepository.findById(p.getId()).orElseThrow();
        assertThat(despues.getStockActual()).as("el stock vigente (9) se conserva").isEqualTo(9);
        assertThat(despues.getPrecioVenta()).isEqualTo(12345);
        assertThat(despues.getNombreProducto()).isEqualTo("Edit01 renombrado");
    }

    @Test
    @DisplayName("EDIT-02 | carrera editar vs vender: stock final = inicial - ventas exitosas")
    void carreraEditarVsVender() throws InterruptedException {
        int inicial = 10;
        int ventas = 6;
        int ediciones = 4;
        Producto p = crearProductoBase("Edit02", inicial);
        Long id = p.getId();
        int n = ventas + ediciones;

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger ventasOk = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        for (int i = 0; i < ventas; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    venderUno(id);
                    ventasOk.incrementAndGet();
                } catch (Exception ignored) {
                } finally { done.countDown(); }
            });
        }
        for (int i = 0; i < ediciones; i++) {
            final int k = i;
            pool.submit(() -> {
                try {
                    start.await();
                    ProductoRequestDTO dto = new ProductoRequestDTO();
                    dto.setPrecioVenta(11000 + k);
                    dto.setStockActual(inicial); // stock viejo del formulario
                    productoService.actualizarProducto(id, dto, adminUser.getCorreo());
                } catch (Exception ignored) {
                } finally { done.countDown(); }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();

        Producto fin = productoRepository.findById(id).orElseThrow();
        assertThat(ventasOk.get()).isGreaterThan(0);
        assertThat(fin.getStockActual())
            .as("ninguna edicion devuelve el stock a su valor previo")
            .isEqualTo(inicial - ventasOk.get());
    }

    @Test
    @DisplayName("EDIT-03 | alta con stock inicial deja movimiento ENTRADA_INICIAL")
    void altaConStockDejaApertura() {
        Producto creado = productoService.crearProducto(dtoAlta("Edit03", 25), adminUser.getCorreo(), empresa);

        assertThat(creado.getStockActual()).isEqualTo(25);
        List<MovimientoStock> movs = movimientoRepository.findByProductoIdOrderByFechaMovimientoDesc(creado.getId());
        assertThat(movs).hasSize(1);
        MovimientoStock m = movs.get(0);
        assertThat(m.getTipoMovimiento()).isEqualTo(MovimientoStock.ENTRADA_INICIAL);
        assertThat(m.getCantidad()).isEqualTo(25);
        assertThat(m.getStockActualAntes()).isEqualTo(0);
        assertThat(m.getStockActualDespues()).isEqualTo(25);
    }

    @Test
    @DisplayName("EDIT-04 | alta sin stock no deja movimiento")
    void altaSinStockNoDejaMovimiento() {
        Producto creado = productoService.crearProducto(dtoAlta("Edit04", 0), adminUser.getCorreo(), empresa);
        assertThat(movimientoRepository.findByProductoIdOrderByFechaMovimientoDesc(creado.getId())).isEmpty();
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void venderUno(Long id) {
        tx.execute(s -> {
            Producto locked = productoRepository.findByIdForUpdate(id).orElseThrow();
            stockService.descontarPorVentaPOS(locked, 1, "edit-test", "caja@test.cr");
            return null;
        });
    }

    private ProductoRequestDTO dtoAlta(String nombre, int stock) {
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setNombreProducto(nombre);
        dto.setPrecioCompra(5000);
        dto.setPrecioVenta(10000);
        dto.setStockActual(stock);
        dto.setStockMinimo(1);
        dto.setCategoriaId(categoria.getId());
        dto.setBodegaId(bodega.getId());
        return dto;
    }

    private Producto crearProductoBase(String nombre, int stock) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(nombre + "-" + System.nanoTime());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(stock);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
