package com.hotclick.integration;

import com.hotclick.exception.CheckoutOcupadoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.payment.CheckoutValidator;
import com.hotclick.utils.Constants;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MvcResult;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * CONC-01 de punta a punta (Spring + H2 + Hikari reales, ONVO simulado LENTO): con N compras a la vez, el número de
 * compras que hablan con ONVO y de conexiones de base de datos ocupadas por el checkout no pasa del tope, el resto
 * recibe 503 «ocupado» rápido (no 500, no 30 s de espera) y las demás peticiones de la app siguen respondiendo.
 * Un segundo caso, con el mismo producto, comprueba que un lock vencido sale como 409 limpio.
 * Se bajan los topes (3 cupos, 300 ms) solo para que la prueba sea corta y determinista.
 */
@DisplayName("[CONC-01] Checkout con ONVO lento: cupos, conexiones y respuestas limpias")
@TestPropertySource(properties = {
    "hotclick.checkout.proveedor.max-concurrentes=3",
    "hotclick.checkout.proveedor.espera-max-ms=300",
    "hotclick.checkout.lock-timeout-ms=4000",
    "hotclick.checkout.invitado.max-unidades-por-producto=100",
    "hotclick.checkout.invitado.max-unidades-pendientes=1000"})
class CheckoutContencionIntegracionTest extends BaseIntegrationTest {

    private static final int CUPOS = 3;

    @MockitoBean private OnvoService onvoService;
    @Autowired private CheckoutValidator checkoutValidator;
    @Autowired private DataSource dataSource;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PagoRepository pagoRepository;

    private Object onvoEnabledPrevio;
    private Empresa empresa;
    private Categoria categoria;
    private Bodega bodega;
    private final AtomicInteger correo = new AtomicInteger();
    private final AtomicInteger onvoEnVuelo = new AtomicInteger();
    private final AtomicInteger onvoMaxEnVuelo = new AtomicInteger();
    private final AtomicLong sesiones = new AtomicLong(); // ids únicos (nanoTime puede repetirse entre hilos)
    private volatile long retardoOnvoMs = 1000;

    @BeforeEach
    void armar() {
        onvoEnabledPrevio = ReflectionTestUtils.getField(checkoutValidator, "onvoEnabled");
        ReflectionTestUtils.setField(checkoutValidator, "onvoEnabled", true);
        when(onvoService.isMockMode()).thenReturn(false);
        when(onvoService.isPagosDisponibles()).thenReturn(true);
        when(onvoService.modoEsperado()).thenReturn("live");
        // ONVO LENTO: la sesión tarda retardoOnvoMs; se cuentan las llamadas simultáneas.
        when(onvoService.crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), any()))
            .thenAnswer(inv -> {
                onvoMaxEnVuelo.accumulateAndGet(onvoEnVuelo.incrementAndGet(), Math::max);
                try {
                    Thread.sleep(retardoOnvoMs);
                } finally {
                    onvoEnVuelo.decrementAndGet();
                }
                return new OnvoService.OnvoCheckoutSession("cs_lento_" + sesiones.incrementAndGet(), "https://checkout.test/onvo");
            });

        empresa = new Empresa();
        empresa.setNombreEmpresa("Contencion Inc");
        empresa.setSlug("contencion-" + System.nanoTime());
        empresa.setCorreoEmpresa("contencion" + System.nanoTime() + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa = empresaRepository.saveAndFlush(empresa);
        categoria = new Categoria();
        categoria.setNombreCategoria("Cat-Contencion");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);
        bodega = new Bodega();
        bodega.setNombreBodega("Bodega Contencion");
        bodega.setDireccionExacta("Calle Test");
        bodega.setTelefono("00000007");
        bodega.setHorarioApertura(java.time.LocalTime.of(8, 0));
        bodega.setHorarioCierre(java.time.LocalTime.of(18, 0));
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega.setPermiteRetiroCliente(true);
        bodega = bodegaRepository.saveAndFlush(bodega);
    }

    @AfterEach
    void limpiar() {
        ReflectionTestUtils.setField(checkoutValidator, "onvoEnabled", onvoEnabledPrevio);
        pagoRepository.deleteAll();
        pedidoRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Producto producto(String nombre) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("SKU-CONT-" + System.nanoTime() + "-" + correo.incrementAndGet());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(50);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        return productoRepository.saveAndFlush(p);
    }

    /** Checkout de invitado por HTTP (misma ruta del comprador): devuelve el resultado completo para mirar estado y cabeceras. */
    private MvcResult comprar(Long productoId) throws Exception {
        int n = correo.incrementAndGet();
        String body = """
            {"bodegaId":%d,"metodoEnvio":"%s","provider":"ONVO","guestEmail":"cont%d@test.cr",
             "guestPhone":"7777%04d","items":[{"productoId":%d,"cantidad":1}]}
            """.formatted(bodega.getId(), Constants.ENVIO_RETIRO, n, n, productoId);
        return mockMvc.perform(post("/api/payments/guest-checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", "203.0.113." + (n % 250 + 1))
                .content(body))
            .andReturn();
    }

    @Test
    @DisplayName("12 compras con ONVO a 1 s y 3 cupos: ≤3 en ONVO, ≤3 conexiones del checkout, el resto 503 rápido, la app sigue respondiendo")
    void onvoLentoNoAgotaElPool() throws Exception {
        retardoOnvoMs = 1000;
        int compradores = 12;
        List<Long> productos = new ArrayList<>();
        for (int i = 0; i < compradores; i++) productos.add(producto("Producto contencion " + i).getId());

        HikariPoolMXBean pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
        AtomicInteger maxActivas = new AtomicInteger();
        AtomicLong maxSondeoMs = new AtomicLong();
        AtomicBoolean corriendo = new AtomicBoolean(true);

        // «Otras peticiones de la app» (login, catálogo, webhooks): una consulta simple cada 40 ms, midiendo cuánto tarda.
        Thread sondeo = new Thread(() -> {
            while (corriendo.get()) {
                long t0 = System.nanoTime();
                jdbcTemplate.queryForObject("SELECT 1", Integer.class);
                maxSondeoMs.accumulateAndGet(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0), Math::max);
                try { Thread.sleep(40); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            }
        }, "sondeo-app");
        // Muestreo aparte de las conexiones ocupadas (el sondeo se bloquearía justo cuando el pool se satura).
        Thread muestreo = new Thread(() -> {
            while (corriendo.get()) {
                maxActivas.accumulateAndGet(pool.getActiveConnections(), Math::max);
                try { Thread.sleep(5); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            }
        }, "muestreo-hikari");
        sondeo.start();
        muestreo.start();

        ExecutorService hilos = Executors.newFixedThreadPool(compradores);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<MvcResult>> futuros = new ArrayList<>();
        long inicio = System.nanoTime();
        try {
            for (Long id : productos) {
                futuros.add(hilos.submit(() -> { salida.await(); return comprar(id); }));
            }
            salida.countDown();
            int ok = 0;
            int ocupado503 = 0;
            long maxRechazoMs = 0;
            for (Future<MvcResult> f : futuros) {
                MvcResult r = f.get(60, TimeUnit.SECONDS);
                int status = r.getResponse().getStatus();
                if (status == 200) {
                    ok++;
                } else {
                    assertThat(status).as("rechazo por contención, nunca 500: %s", r.getResponse().getContentAsString())
                        .isEqualTo(503);
                    assertThat(r.getResponse().getHeader("Retry-After")).isEqualTo("5");
                    assertThat(r.getResponse().getContentAsString())
                        .contains(CheckoutOcupadoException.CODIGO_PROVEEDOR)
                        .contains(CheckoutOcupadoException.MENSAJE_PROVEEDOR);
                    ocupado503++;
                }
            }
            long totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);

            assertThat(onvoMaxEnVuelo.get()).as("compras hablando con ONVO a la vez").isLessThanOrEqualTo(CUPOS);
            assertThat(ok).as("las del cupo terminan bien").isGreaterThanOrEqualTo(CUPOS);
            assertThat(ocupado503).as("las que no alcanzan cupo reciben 503").isGreaterThanOrEqualTo(compradores - 2 * CUPOS);
            assertThat(ok + ocupado503).isEqualTo(compradores);
            // Cada compra exitosa dejó su pedido y su pago; ninguna rechazada dejó rastro ni stock reservado.
            assertThat(pedidoRepository.count()).isEqualTo(ok);
            assertThat(pagoRepository.count()).isEqualTo(ok);
            long reservado = productoRepository.findAll().stream().mapToLong(Producto::getStockReservado).sum();
            assertThat(reservado).isEqualTo(ok);

            corriendo.set(false);
            sondeo.join(5_000);
            muestreo.join(5_000);
            System.out.println("[conc01-it] ok=" + ok + " rechazadas_503=" + ocupado503
                + " onvo_max_en_vuelo=" + onvoMaxEnVuelo.get() + " hikari_activas_max=" + maxActivas.get()
                + "/" + dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize()
                + " sondeo_max_ms=" + maxSondeoMs.get() + " total_ms=" + totalMs);
            // Sin tope el checkout se llevaba las 10 (línea base medida: 10/10 y el sondeo esperó ~1,6 s). Con 3 cupos el
            // checkout usa ≤3; el margen cubre las consultas cortas de otros hilos (eventos posteriores al commit, sondeo).
            int tamanoPool = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();
            assertThat(maxActivas.get()).as("el pool nunca se acerca a saturarse").isLessThanOrEqualTo(tamanoPool - 3);
            assertThat(maxSondeoMs.get()).as("una consulta simple de otra petición nunca esperó por conexión").isLessThan(1_000);
        } finally {
            corriendo.set(false);
            hilos.shutdownNow();
        }
    }

    @Test
    @DisplayName("mismo producto con la primera compra retenida en ONVO: la segunda vence el lock y responde 409 limpio (no 500 ni cuelgue)")
    void lockVencidoSale409() throws Exception {
        retardoOnvoMs = 4500; // más que el lock timeout de H2 (2 s): la segunda no puede esperar a que termine la primera
        Long productoId = producto("Producto en disputa").getId();
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> primera = hilos.submit(() -> comprar(productoId));
            // La primera ya tomó el lock del producto cuando entra a ONVO.
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (onvoEnVuelo.get() == 0 && System.nanoTime() < limite) Thread.sleep(20);
            assertThat(onvoEnVuelo.get()).as("la primera compra ya está en ONVO con el producto bloqueado").isEqualTo(1);

            long t0 = System.nanoTime();
            MvcResult segunda = comprar(productoId);
            long esperaMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);

            assertThat(segunda.getResponse().getStatus()).as(segunda.getResponse().getContentAsString()).isEqualTo(409);
            assertThat(segunda.getResponse().getContentAsString())
                .contains(CheckoutOcupadoException.CODIGO_PRODUCTO)
                .contains(CheckoutOcupadoException.MENSAJE_PRODUCTO);
            assertThat(esperaMs).as("no esperó a que terminara ONVO (4,5 s)").isLessThan(4_000);

            assertThat(primera.get(60, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
            Producto p = productoRepository.findById(productoId).orElseThrow();
            assertThat(p.getStockReservado()).as("solo la primera compra reservó").isEqualTo(1);
            assertThat(pedidoRepository.count()).isEqualTo(1);
            System.out.println("[conc01-it] segunda compra: 409 tras " + esperaMs + " ms con el producto bloqueado");
        } finally {
            hilos.shutdownNow();
        }
    }
}
