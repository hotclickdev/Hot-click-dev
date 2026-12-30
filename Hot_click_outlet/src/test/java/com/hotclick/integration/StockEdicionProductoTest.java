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

        // Errores de los hilos: ninguno es esperado (el lock de fila serializa venta y edicion, sin negativos).
        List<Throwable> errores = new CopyOnWriteArrayList<>();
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
                } catch (Exception e) {
                    errores.add(e);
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
                } catch (Exception e) {
                    errores.add(e);
                } finally { done.countDown(); }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();

        assertThat(errores).as("ningun hilo debe fallar").isEmpty();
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

    @Test
    @DisplayName("EDIT-05 | con stockBase, el cambio es un delta relativo: la venta concurrente no se pierde y queda kardex")
    void deltaRelativoConservaVentaYDejaKardex() {
        Producto p = crearProductoBase("Edit05", 10);
        venderUno(p.getId()); // stock vigente 9; el formulario cargo 10

        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setStockBase(10);
        dto.setStockActual(15); // el usuario sumo 5 viendo 10
        dto.setPrecioVenta(10000);
        productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo());

        assertThat(productoRepository.findById(p.getId()).orElseThrow().getStockActual())
            .as("9 vigente + 5 = 14 (no 15)").isEqualTo(14);
        List<MovimientoStock> movs = movimientoRepository.findByProductoIdOrderByFechaMovimientoDesc(p.getId());
        assertThat(movs).anyMatch(m -> MovimientoStock.AJUSTE_ENTRADA.equals(m.getTipoMovimiento())
            && m.getCantidad() == 5 && m.getStockActualAntes() == 9 && m.getStockActualDespues() == 14);
    }

    @Test
    @DisplayName("EDIT-06 | bajar stock deja AJUSTE_SALIDA; sin cambio no deja movimiento")
    void bajaDejaSalidaYSinCambioNada() {
        Producto p = crearProductoBase("Edit06", 10);
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setStockBase(10);
        dto.setStockActual(7);
        productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo());
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getStockActual()).isEqualTo(7);
        List<MovimientoStock> movs = movimientoRepository.findByProductoIdOrderByFechaMovimientoDesc(p.getId());
        assertThat(movs).hasSize(1);
        assertThat(movs.get(0).getTipoMovimiento()).isEqualTo(MovimientoStock.AJUSTE_SALIDA);
        assertThat(movs.get(0).getCantidad()).isEqualTo(3);

        ProductoRequestDTO igual = new ProductoRequestDTO();
        igual.setStockBase(7);
        igual.setStockActual(7);
        productoService.actualizarProducto(p.getId(), igual, adminUser.getCorreo());
        assertThat(movimientoRepository.findByProductoIdOrderByFechaMovimientoDesc(p.getId())).hasSize(1);
    }

    @Test
    @DisplayName("EDIT-07 | una baja que dejaria el stock negativo se rechaza con mensaje claro y no cambia nada")
    void negativoSeRechaza() {
        Producto p = crearProductoBase("Edit07", 10);
        for (int i = 0; i < 8; i++) venderUno(p.getId()); // vigente 2; el formulario cargo 10

        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setNombreProducto("No debe guardarse");
        dto.setStockBase(10);
        dto.setStockActual(5); // delta -5 sobre 2 => -3
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("No se puede bajar el stock");

        Producto fin = productoRepository.findById(p.getId()).orElseThrow();
        assertThat(fin.getStockActual()).isEqualTo(2);
        assertThat(fin.getNombreProducto()).isEqualTo("Edit07");
    }

    @Test
    @DisplayName("EDIT-08 | carrera editar-ajuste (+delta) vs vender: ninguna venta se pierde")
    void carreraAjusteVsVender() throws InterruptedException {
        int inicial = 10;
        int ventas = 6;
        int ediciones = 3; // cada una suma +2 sobre lo que vio (10)
        Producto p = crearProductoBase("Edit08", inicial);
        Long id = p.getId();
        int n = ventas + ediciones;

        // Errores de los hilos: ninguno es esperado (el lock de fila serializa venta y edicion, sin negativos).
        List<Throwable> errores = new CopyOnWriteArrayList<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger ventasOk = new AtomicInteger();
        AtomicInteger edicionesOk = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        for (int i = 0; i < ventas; i++) {
            pool.submit(() -> {
                try { start.await(); venderUno(id); ventasOk.incrementAndGet(); }
                catch (Exception e) { errores.add(e); } finally { done.countDown(); }
            });
        }
        for (int i = 0; i < ediciones; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    ProductoRequestDTO dto = new ProductoRequestDTO();
                    dto.setPrecioVenta(11000);
                    dto.setStockBase(inicial);
                    dto.setStockActual(inicial + 2);
                    productoService.actualizarProducto(id, dto, adminUser.getCorreo());
                    edicionesOk.incrementAndGet();
                } catch (Exception e) { errores.add(e); } finally { done.countDown(); }
            });
        }
        start.countDown();
        assertThat(done.await(40, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();

        assertThat(errores).as("ningun hilo debe fallar").isEmpty();
        Producto fin = productoRepository.findById(id).orElseThrow();
        assertThat(fin.getStockActual())
            .as("stock = inicial + 2*ediciones - ventas (ninguna venta pisada)")
            .isEqualTo(inicial + 2 * edicionesOk.get() - ventasOk.get());
    }

    @Test
    @DisplayName("EDIT-09 | S-1: precio + delta desbordado => no se guarda nada (ni precio) y el producto queda igual")
    void deltaDesbordadoNoGuardaPrecio() {
        Producto p = crearProductoBase("Edit09", 2);
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setPrecioVenta(99999);
        dto.setNombreProducto("Nombre nuevo");
        dto.setStockBase(0);
        dto.setStockActual(Integer.MAX_VALUE);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo()))
            .isInstanceOf(IllegalArgumentException.class);

        Producto fin = productoRepository.findById(p.getId()).orElseThrow();
        assertThat(fin.getPrecioVenta()).isEqualTo(10000);
        assertThat(fin.getNombreProducto()).isEqualTo("Edit09");
        assertThat(fin.getStockActual()).isEqualTo(2);
        assertThat(movimientoRepository.findByProductoIdOrderByFechaMovimientoDesc(p.getId())).isEmpty();
    }

    @Test
    @DisplayName("EDIT-10 | S-3: un delta mayor al tope (100000) se rechaza con mensaje propio")
    void deltaMayorAlTopeSeRechaza() {
        Producto p = crearProductoBase("Edit10", 5);
        ProductoRequestDTO dto = new ProductoRequestDTO();
        dto.setPrecioVenta(12000);
        dto.setStockBase(5);
        dto.setStockActual(5 + 100_001);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("no puede superar");
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getPrecioVenta()).isEqualTo(10000);

        dto.setStockActual(5 + 100_000); // exactamente el tope: permitido
        productoService.actualizarProducto(p.getId(), dto, adminUser.getCorreo());
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getStockActual()).isEqualTo(100_005);
    }

    @Test
    @DisplayName("EDIT-11 | N-031: una edicion no sube el stock sobre el tope, pero si lo puede bajar")
    void topeDeStockAlEditar() {
        int tope = com.hotclick.utils.LimitesProducto.STOCK_MAX;
        Producto p = crearProductoBase("Edit11", tope);
        ProductoRequestDTO sube = new ProductoRequestDTO();
        sube.setPrecioVenta(12000);
        sube.setStockBase(tope);
        sube.setStockActual(tope + 1);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> productoService.actualizarProducto(p.getId(), sube, adminUser.getCorreo()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(com.hotclick.utils.LimitesProducto.MSG_STOCK_MAX);
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getPrecioVenta()).isEqualTo(10000);

        Producto pasado = crearProductoBase("Edit11b", tope + 500);
        ProductoRequestDTO baja = new ProductoRequestDTO();
        baja.setStockBase(tope + 500);
        baja.setStockActual(tope + 400);
        productoService.actualizarProducto(pasado.getId(), baja, adminUser.getCorreo());
        assertThat(productoRepository.findById(pasado.getId()).orElseThrow().getStockActual()).isEqualTo(tope + 400);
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
