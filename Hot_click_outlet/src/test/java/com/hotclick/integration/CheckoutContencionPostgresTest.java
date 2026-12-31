package com.hotclick.integration;

import com.hotclick.exception.CheckoutOcupadoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.payment.CheckoutContencion;
import com.hotclick.service.payment.CheckoutValidator;
import com.hotclick.service.sinpe.SinpeOnvoMarketplaceService;
import com.hotclick.service.sinpe.SinpeOnvoMarketplaceService.Resultado;
import com.hotclick.utils.Constants;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * PR #1029 (CONC-01 y CONC-02) sobre PostgreSQL REAL: lo que H2 no puede demostrar.
 * <ol>
 *   <li>El {@code SET LOCAL lock_timeout} del checkout se ejecuta de verdad detrás de la transacción de
 *       {@link CheckoutContencion} (a), y el 55P03 real de Postgres sale como 409 limpio sin pedido, pago ni stock
 *       reservado (b).</li>
 *   <li>Dos webhooks SINPE {@code succeeded} simultáneos, con locks reales (los dos esperan el FOR UPDATE del Pago):
 *       uno CONFIRMADO, otro DUPLICADO, stock descontado una vez y una sola acreditación de billetera (c).</li>
 * </ol>
 * Opt-in con {@code HC_PG_TEST_URL}, igual que {@link PagoOnvoGrupoLocksPostgresTest}: un Postgres DESECHABLE (nunca el
 * 5432 de QA ni producción). Esquema propio {@value #SCHEMA}, recreado al arrancar. ONVO es un doble: no hay red ni
 * tarjetas. Sin la variable JUnit la omite.
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DisplayName("PR #1029 PG | checkout: lock_timeout real, 409 limpio y webhook SINPE concurrente con locks reales")
@TestPropertySource(properties = {
    "hotclick.checkout.proveedor.max-concurrentes=5",
    "hotclick.checkout.proveedor.espera-max-ms=300",
    "hotclick.checkout.lock-timeout-ms=1500",
    "hotclick.checkout.invitado.max-unidades-por-producto=100",
    "hotclick.checkout.invitado.max-unidades-pendientes=1000"})
class CheckoutContencionPostgresTest extends BaseIntegrationTest {

    static final String SCHEMA = "hc_pr1029_conc";
    private static final int LOCK_TIMEOUT_MS = 1500;
    private static final String INTENT = "pi_pr1029_pg_intent";
    private static final String TOKEN = SinpeOnvoMarketplaceService.PREFIJO + INTENT;
    private static final String EVENTO = "payment-intent.succeeded";

    private static String urlBase;
    private static String usuario;
    private static String clave;

    @DynamicPropertySource
    static void postgres(DynamicPropertyRegistry r) {
        separar(System.getenv("HC_PG_TEST_URL"));
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(urlBase, usuario, clave));
        admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        admin.execute("CREATE SCHEMA " + SCHEMA);
        r.add("spring.datasource.url", CheckoutContencionPostgresTest::urlEsquema);
        r.add("spring.datasource.username", () -> usuario);
        r.add("spring.datasource.password", () -> clave);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        r.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        r.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        r.add("spring.jpa.hibernate.ddl-auto", () -> "create");
        r.add("spring.flyway.enabled", () -> "false");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
    }

    private static void separar(String url) {
        int q = url.indexOf('?');
        StringBuilder resto = new StringBuilder();
        if (q >= 0) {
            for (String par : url.substring(q + 1).split("&")) {
                String[] kv = par.split("=", 2);
                String v = kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
                if ("user".equals(kv[0])) usuario = v;
                else if ("password".equals(kv[0])) clave = v;
                else resto.append(resto.length() == 0 ? "" : "&").append(par);
            }
        }
        urlBase = (q >= 0 ? url.substring(0, q) : url) + (resto.length() > 0 ? "?" + resto : "");
    }

    private static String urlEsquema() {
        return urlBase + (urlBase.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA;
    }

    /** Conexión JDBC propia (fuera del pool de la app) para retener locks a mano y para sondear pg_stat_activity. */
    private static Connection conexionAparte() throws SQLException {
        Connection c = DriverManager.getConnection(urlEsquema(), usuario, clave);
        c.setAutoCommit(false);
        return c;
    }

    @MockitoBean private OnvoService onvoService;

    @Autowired private CheckoutValidator checkoutValidator;
    @Autowired private CheckoutContencion contencion;
    @Autowired private SinpeOnvoMarketplaceService sinpe;
    @Autowired private PlatformTransactionManager txManager;
    @Autowired private MeterRegistry meterRegistry;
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
    private final AtomicLong sesiones = new AtomicLong();
    private volatile long retardoOnvoMs = 5000;
    private ExecutorService hilos;

    @BeforeEach
    void armar() {
        hilos = Executors.newFixedThreadPool(6);
        onvoEnabledPrevio = ReflectionTestUtils.getField(checkoutValidator, "onvoEnabled");
        ReflectionTestUtils.setField(checkoutValidator, "onvoEnabled", true);
        when(onvoService.isMockMode()).thenReturn(false);
        when(onvoService.isPagosDisponibles()).thenReturn(true);
        when(onvoService.modoEsperado()).thenReturn("live");
        when(onvoService.crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), any()))
            .thenAnswer(inv -> {
                onvoEnVuelo.incrementAndGet();
                try {
                    Thread.sleep(retardoOnvoMs);
                } finally {
                    onvoEnVuelo.decrementAndGet();
                }
                return new OnvoService.OnvoCheckoutSession("cs_pg1029_" + sesiones.incrementAndGet(), "https://checkout.test/onvo");
            });

        String slug = "pr1029pg-" + System.nanoTime();
        empresa = new Empresa();
        empresa.setNombreEmpresa("PR1029 PG");
        empresa.setSlug(slug);
        empresa.setCorreoEmpresa(slug + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa = empresaRepository.saveAndFlush(empresa);
        categoria = new Categoria();
        categoria.setNombreCategoria("Cat-PR1029PG-" + System.nanoTime());
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);
        bodega = new Bodega();
        bodega.setNombreBodega("Bodega PR1029 PG");
        bodega.setDireccionExacta("Calle Test");
        bodega.setTelefono("00000009");
        bodega.setProvincia("San José");
        bodega.setCanton("Escazú");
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
        hilos.shutdownNow();
        ReflectionTestUtils.setField(checkoutValidator, "onvoEnabled", onvoEnabledPrevio);
        jdbcTemplate.execute("TRUNCATE hot_click_webhook_event_tb, hot_click_wallet_transaccion_tb, hot_click_wallet_tb, "
            + "hot_click_movimiento_stock_tb, hot_click_pago_tb, hot_click_pedido_item_tb, hot_click_pedido_tb, "
            + "hot_click_producto_tb, hot_click_categoria_tb, hot_click_bodega_tb, hot_click_empresa_tb CASCADE");
    }

    // ── Fixtures ───────────────────────────────────────────────────────────────

    private Producto producto(String nombre, int stock, int reservado) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("SKU-P1029-" + System.nanoTime() + "-" + correo.incrementAndGet());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(stock);
        p.setStockReservado(reservado);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setEsPersonalizado(false);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        return productoRepository.saveAndFlush(p);
    }

    /** Checkout de invitado por HTTP (la misma ruta del comprador). */
    private MvcResult comprar(Long productoId) throws Exception {
        int n = correo.incrementAndGet();
        String body = """
            {"bodegaId":%d,"metodoEnvio":"%s","provider":"ONVO","guestEmail":"pg1029-%d@test.cr",
             "guestPhone":"7777%04d","items":[{"productoId":%d,"cantidad":1}]}
            """.formatted(bodega.getId(), Constants.ENVIO_RETIRO, n, n, productoId);
        return mockMvc.perform(post("/api/payments/guest-checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", "203.0.113." + (n % 250 + 1))
                .content(body))
            .andReturn();
    }

    private int contar(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }

    private int enEsperaDeLock(int pidExcluido) throws SQLException {
        try (Connection c = DriverManager.getConnection(urlEsquema(), usuario, clave);
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database() "
                 + "AND wait_event_type = 'Lock' AND pid <> " + pidExcluido)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static int pid(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** Causa del fallo del futuro, null si terminó bien, o TimeoutException si no terminó en el plazo. */
    private static Throwable causaHasta(Future<?> f, long segundos) throws Exception {
        try {
            f.get(segundos, TimeUnit.SECONDS);
            return null;
        } catch (java.util.concurrent.TimeoutException e) {
            return e;
        } catch (java.util.concurrent.ExecutionException e) {
            return e.getCause();
        }
    }

    private double contador(String nombre) {
        var c = meterRegistry.find(nombre).counter();
        return c == null ? 0 : c.count();
    }

    // ── (a) SET LOCAL lock_timeout se ejecuta de verdad detrás de la transacción de la plantilla ──────────────────

    @Test
    @DisplayName("SET LOCAL lock_timeout vale DENTRO de la transacción del checkout (1500 ms), no se filtra a la conexión y no toca una transacción ajena")
    void setLocalFuncionaDetrasDeLaTransaccionDeLaPlantilla() throws Exception {
        // Premisa: el servidor desechable no tiene lock_timeout global (0 = esperar para siempre). Sin el SET LOCAL del
        // checkout, un lock retenido haría esperar hasta que el dueño lo suelte.
        try (Connection c = DriverManager.getConnection(urlEsquema(), usuario, clave);
             Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SHOW lock_timeout")) {
            rs.next();
            assertThat(rs.getString(1)).as("lock_timeout por defecto del servidor").isEqualTo("0");
        }

        String sql = "SELECT current_setting('lock_timeout')";
        List<String> visto = new ArrayList<>();

        // 1) Dentro de contencion.ejecutar: la plantilla abre la transacción y el tope queda puesto.
        String dentro = contencion.ejecutar(false, () -> jdbcTemplate.queryForObject(sql, String.class));
        assertThat(dentro).as("lock_timeout dentro de la transacción del checkout").isEqualTo(LOCK_TIMEOUT_MS + "ms");

        // 2) SET LOCAL muere con la transacción: la misma conexión, en una transacción posterior, vuelve a 0.
        for (int i = 0; i < 5; i++) {
            visto.add(new TransactionTemplate(txManager).execute(s -> jdbcTemplate.queryForObject(sql, String.class)));
        }
        assertThat(visto).as("el tope no se filtra a otras transacciones del pool").containsOnly("0");

        // 3) Un fallo dentro de la compra revierte y deja la conexión limpia (sin tope ni transacción colgada).
        assertThatThrownBy(() -> contencion.ejecutar(false, () -> {
            assertThat(jdbcTemplate.queryForObject(sql, String.class)).isEqualTo(LOCK_TIMEOUT_MS + "ms");
            throw new IllegalStateException("falla de la compra");
        })).isInstanceOf(IllegalStateException.class);
        String trasElFallo = new TransactionTemplate(txManager).execute(s -> jdbcTemplate.queryForObject(sql, String.class));
        assertThat(trasElFallo).isEqualTo("0");

        // 4) Si quien llama ya tenía una transacción abierta (encargos, Telegram), la compra se une a ella y NO se le
        //    cambia el lock_timeout (decisión documentada en CheckoutContencion): sigue en 0.
        String ajena = new TransactionTemplate(txManager).execute(s ->
            contencion.ejecutar(false, () -> jdbcTemplate.queryForObject(sql, String.class)));
        assertThat(ajena).as("transacción ajena: sin SET LOCAL").isEqualTo("0");
    }

    @Test
    @DisplayName("55P03 real de Postgres: el lock retenido por otra sesión vence a los ~1,5 s, sale como CheckoutOcupadoException(PRODUCTO_EN_USO) y la métrica lo cuenta")
    void lockVencidoRealSeTraduceACheckoutOcupado() throws Exception {
        Producto p = producto("Producto retenido", 10, 0);
        double antes = contador("hotclick.checkout.locks.vencidos");
        try (Connection retenedor = conexionAparte(); Statement st = retenedor.createStatement()) {
            st.executeQuery("SELECT 1 FROM hot_click_producto_tb WHERE id_producto = " + p.getId() + " FOR UPDATE").close();
            long t0 = System.nanoTime();
            Future<Integer> intento = hilos.submit(() -> contencion.ejecutar(false, () ->
                jdbcTemplate.queryForObject("SELECT stock_actual FROM hot_click_producto_tb WHERE id_producto = ? FOR UPDATE",
                    Integer.class, p.getId())));
            // Acotado: si el tope no funcionara, la prueba FALLA a los 20 s en vez de colgarse esperando al retenedor.
            Throwable error = causaHasta(intento, 20);
            long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
            retenedor.rollback();
            assertThat(error).as("sin lock_timeout el intento seguiría esperando al retenedor").isInstanceOf(CheckoutOcupadoException.class);
            assertThat(((CheckoutOcupadoException) error).getCausa()).isEqualTo(CheckoutOcupadoException.Causa.PRODUCTO_EN_USO);
            assertThat(ms).as("esperó el lock_timeout de 1500 ms (el retenedor nunca lo soltó), ni antes ni sin tope")
                .isBetween((long) LOCK_TIMEOUT_MS - 300, LOCK_TIMEOUT_MS + 2500L);
            System.out.println("[pr1029-pg] lock real vencido tras " + ms + " ms -> CheckoutOcupadoException(PRODUCTO_EN_USO)");
        }
        assertThat(contador("hotclick.checkout.locks.vencidos")).isEqualTo(antes + 1);
        // Liberado el retenedor, la misma operación pasa: no quedó nada colgado.
        Integer stockTrasLiberar = contencion.ejecutar(false, () -> jdbcTemplate.queryForObject(
            "SELECT stock_actual FROM hot_click_producto_tb WHERE id_producto = ? FOR UPDATE", Integer.class, p.getId()));
        assertThat(stockTrasLiberar).isEqualTo(10);
    }

    // ── (b) Checkout completo por HTTP: segunda compra del mismo producto con la primera reteniendo el lock ─────────

    @Test
    @DisplayName("segunda compra del mismo producto con la primera en ONVO reteniendo el lock: 409 limpio por lock_timeout real y sin pedido, pago ni stock reservado")
    void segundaCompraVence409YNoDejaRastro() throws Exception {
        retardoOnvoMs = 6000; // la primera retiene el producto bloqueado mucho más que el lock_timeout (1,5 s)
        Producto producto = producto("Producto en disputa PG", 50, 0);
        Future<MvcResult> primera = hilos.submit(() -> comprar(producto.getId()));
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (onvoEnVuelo.get() == 0 && System.nanoTime() < limite) Thread.sleep(20);
        assertThat(onvoEnVuelo.get()).as("la primera compra ya está en ONVO con el producto bloqueado").isEqualTo(1);

        double vencidosAntes = contador("hotclick.checkout.locks.vencidos");
        long t0 = System.nanoTime();
        // Acotado: sin el tope, la segunda esperaría a la primera (6 s) y la prueba fallaría aquí en vez de colgarse.
        MvcResult segunda = hilos.submit(() -> comprar(producto.getId())).get(25, TimeUnit.SECONDS);
        long esperaMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);

        assertThat(segunda.getResponse().getStatus()).as(segunda.getResponse().getContentAsString()).isEqualTo(409);
        assertThat(segunda.getResponse().getContentAsString())
            .contains(CheckoutOcupadoException.CODIGO_PRODUCTO)
            .contains(CheckoutOcupadoException.MENSAJE_PRODUCTO);
        // Sin el SET LOCAL el servidor esperaría al commit de la primera (~6 s) y la segunda terminaría en 200 o en otro error.
        assertThat(esperaMs).as("venció por lock_timeout (1,5 s), no esperó a ONVO (6 s)")
            .isBetween((long) LOCK_TIMEOUT_MS - 300, 4500L);
        assertThat(contador("hotclick.checkout.locks.vencidos")).isEqualTo(vencidosAntes + 1);

        // La segunda no dejó NADA: ni pedido, ni pago, ni stock reservado, ni el usuario invitado que se creó en su transacción.
        assertThat(contar("SELECT COUNT(*) FROM hot_click_pedido_tb")).as("pedidos mientras la primera sigue en ONVO").isZero();
        assertThat(contar("SELECT COUNT(*) FROM hot_click_pago_tb")).isZero();
        assertThat(contar("SELECT stock_reservado FROM hot_click_producto_tb WHERE id_producto = ?", producto.getId()))
            .as("la reserva de la primera aún no hizo commit").isZero();

        MvcResult resultadoPrimera = primera.get(60, TimeUnit.SECONDS);
        assertThat(resultadoPrimera.getResponse().getStatus()).as(resultadoPrimera.getResponse().getContentAsString()).isEqualTo(200);
        assertThat(contar("SELECT COUNT(*) FROM hot_click_pedido_tb")).as("solo el pedido de la primera").isEqualTo(1);
        assertThat(contar("SELECT COUNT(*) FROM hot_click_pago_tb")).isEqualTo(1);
        assertThat(contar("SELECT stock_reservado FROM hot_click_producto_tb WHERE id_producto = ?", producto.getId()))
            .as("solo reservó la primera").isEqualTo(1);
        assertThat(contar("SELECT stock_actual FROM hot_click_producto_tb WHERE id_producto = ?", producto.getId())).isEqualTo(50);
        assertThat(usuarioRepository.findAll().stream().map(u -> u.getCorreo()).filter(c -> c != null && c.startsWith("pg1029-")).count())
            .as("solo el invitado de la primera compra quedó creado").isEqualTo(1);
        System.out.println("[pr1029-pg] segunda compra: 409 tras " + esperaMs + " ms con el producto bloqueado por la primera");
    }

    // ── (c) Dos webhooks SINPE succeeded simultáneos con locks reales ─────────────────────────────────────────────

    private Pedido pedidoSinpeConPago(Producto producto) {
        Pedido p = new Pedido();
        p.setNumeroPedido("P1029-" + (System.nanoTime() % 1_000_000_000L)); // varchar(20)
        p.setStockReservadoEn(LocalDateTime.now());
        p.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        p.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        // POS: las ventas POS acreditan la billetera al confirmar el pago (las web esperan a la entrega).
        p.setOrigen("POS");
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setSubtotal(10000);
        p.setTotalPedido(10000);
        p.setCostoTotalProductos(7000);
        p.setUtilidadBruta(3000);
        p.setMetodoPago(Constants.PROVEEDOR_SINPE);
        p.setMetodoEnvio(Constants.ENVIO_RETIRO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        PedidoItem item = new PedidoItem();
        item.setCantidad(1);
        item.setPrecioUnitarioMomento(10000);
        item.setCostoUnitarioMomento(7000);
        item.setSubtotalItem(10000);
        item.setUtilidadItem(3000);
        item.setProducto(producto);
        item.setPedido(p);
        p.setItems(new ArrayList<>(List.of(item)));
        p = pedidoRepository.saveAndFlush(p);

        Pago pago = new Pago();
        pago.setMerchantToken(TOKEN);
        pago.setMonto(10000);
        pago.setMoneda("CRC");
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_PENDIENTE);
        pago.setPedido(p);
        pago.setUsuario(testUser);
        pago.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        pagoRepository.saveAndFlush(pago);
        return p;
    }

    @Test
    @DisplayName("dos webhooks SINPE succeeded a la vez, ambos esperando el FOR UPDATE del Pago: un CONFIRMADO y un DUPLICADO, stock descontado una vez, una sola acreditación de billetera")
    void dosWebhooksSimultaneosConfirmanUnaSolaVez() throws Exception {
        Producto producto = producto("Producto webhook PG", 10, 1);
        Pedido pedido = pedidoSinpeConPago(producto);

        // ONVO dice «pagado» (monto 10 000 colones = 1 000 000 céntimos) y los dos GET se hacen a la vez, SIN lock del Pago.
        CyclicBarrier ambosEnElGet = new CyclicBarrier(2);
        AtomicInteger gets = new AtomicInteger();
        when(onvoService.obtenerPaymentIntent(INTENT)).thenAnswer(inv -> {
            gets.incrementAndGet();
            ambosEnElGet.await(20, TimeUnit.SECONDS);
            return Map.<String, Object>of("id", INTENT, "status", "succeeded", "amount", 1_000_000L,
                "currency", "CRC", "mode", "live");
        });

        List<Resultado> resultados = new ArrayList<>();
        try (Connection retenedor = conexionAparte(); Statement st = retenedor.createStatement()) {
            // Mientras esta sesión retiene el FOR UPDATE del Pago, las dos lecturas y los dos GET ocurren igual (CONC-02).
            st.executeQuery("SELECT 1 FROM hot_click_pago_tb WHERE merchant_token = '" + TOKEN + "' FOR UPDATE").close();
            Callable<Resultado> webhook = () -> sinpe.confirmarPorWebhook(EVENTO, INTENT);
            Future<Resultado> a = hilos.submit(webhook);
            Future<Resultado> b = hilos.submit(webhook);

            int esperando = 0;
            long hasta = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            int miPid = pid(retenedor);
            while (System.nanoTime() < hasta && (esperando = enEsperaDeLock(miPid)) < 2) Thread.sleep(50);
            assertThat(gets.get()).as("los dos webhooks consultaron a ONVO ANTES de pedir el lock del Pago").isEqualTo(2);
            assertThat(esperando).as("las dos sesiones esperan el FOR UPDATE del Pago en PostgreSQL (cola real de locks)").isEqualTo(2);
            // Aún nada confirmado: el retenedor tiene el Pago.
            assertThat(contar("SELECT COUNT(*) FROM hot_click_webhook_event_tb")).isZero();

            retenedor.rollback(); // suelta el Pago: pasan de a una, la 2.ª revalida bajo el lock
            resultados.add(a.get(60, TimeUnit.SECONDS));
            resultados.add(b.get(60, TimeUnit.SECONDS));
        }

        assertThat(resultados).as("un solo CONFIRMADO; el otro ve el pago ya capturado").containsExactlyInAnyOrder(
            Resultado.CONFIRMADO, Resultado.DUPLICADO);
        assertThat(contar("SELECT COUNT(*) FROM hot_click_pago_tb WHERE merchant_token = ? AND estado_pago = ?",
            TOKEN, Constants.PAGO_CAPTURADO)).isEqualTo(1);
        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(contar("SELECT COUNT(*) FROM hot_click_webhook_event_tb WHERE merchant_token = ? AND evento_tipo = ?",
            TOKEN, EVENTO)).as("un solo evento registrado").isEqualTo(1);
        // Stock: 10 -> 9 (consumido una sola vez) y la reserva de 1 liberada una sola vez.
        assertThat(contar("SELECT stock_actual FROM hot_click_producto_tb WHERE id_producto = ?", producto.getId())).isEqualTo(9);
        assertThat(contar("SELECT stock_reservado FROM hot_click_producto_tb WHERE id_producto = ?", producto.getId())).isZero();
        assertThat(contar("SELECT COUNT(*) FROM hot_click_movimiento_stock_tb WHERE tipo_movimiento = 'VENTA'"))
            .as("un solo movimiento de venta").isEqualTo(1);
        // Billetera: una sola acreditación para la empresa del pedido (el ledger es por pedido).
        assertThat(contar("SELECT COUNT(*) FROM hot_click_wallet_transaccion_tb WHERE fk_id_empresa = ?", empresa.getId()))
            .as("una sola acreditación de billetera").isEqualTo(1);
        Long saldo = jdbcTemplate.queryForObject("SELECT saldo_disponible FROM hot_click_wallet_tb WHERE fk_id_empresa = ?",
            Long.class, empresa.getId());
        Long acreditado = jdbcTemplate.queryForObject("SELECT monto FROM hot_click_wallet_transaccion_tb WHERE fk_id_empresa = ?",
            Long.class, empresa.getId());
        assertThat(acreditado).isPositive();
        assertThat(saldo).as("el saldo es exactamente una acreditación, no dos").isEqualTo(acreditado);
        System.out.println("[pr1029-pg] webhooks simultáneos: " + resultados + " | acreditado=" + acreditado + " saldo=" + saldo);
    }

    @Test
    @DisplayName("un tercer aviso del mismo evento después de confirmado sale DUPLICADO sin consultar de nuevo la billetera ni el stock")
    void avisoRepetidoPosteriorEsDuplicado() {
        Producto producto = producto("Producto webhook PG 2", 10, 1);
        Pedido pedido = pedidoSinpeConPago(producto);
        doReturn(Map.<String, Object>of("id", INTENT, "status", "succeeded", "amount", 1_000_000L, "currency", "CRC",
            "mode", "live")).when(onvoService).obtenerPaymentIntent(INTENT);

        assertThat(sinpe.confirmarPorWebhook(EVENTO, INTENT)).isEqualTo(Resultado.CONFIRMADO);
        assertThat(sinpe.confirmarPorWebhook(EVENTO, INTENT)).isEqualTo(Resultado.DUPLICADO);
        assertThat(sinpe.confirmarPorWebhook(EVENTO, INTENT)).isEqualTo(Resultado.DUPLICADO);

        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(contar("SELECT stock_actual FROM hot_click_producto_tb WHERE id_producto = ?", producto.getId())).isEqualTo(9);
        assertThat(contar("SELECT COUNT(*) FROM hot_click_wallet_transaccion_tb WHERE fk_id_empresa = ?", empresa.getId())).isEqualTo(1);
    }
}
