package com.hotclick.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.PoliticaDevolucion;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.PedidoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Política de devoluciones aplicada en el servidor")
class PoliticaDevolucionPedidoTest extends BaseIntegrationTest {

    @Autowired private PedidoService pedidoService;
    @Autowired private EmpresaRepository empresas;
    @Autowired private BodegaRepository bodegas;
    @Autowired private CategoriaRepository categorias;
    @Autowired private ProductoRepository productos;
    @Autowired private PedidoRepository pedidos;
    @Autowired private ObjectMapper json;

    private Empresa empresa;
    private Bodega bodega;
    private Categoria categoria;
    private Producto producto;

    @BeforeEach
    void armar() {
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        String slug = "devol-" + System.nanoTime();
        Empresa e = new Empresa();
        e.setNombreEmpresa("Devoluciones");
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.example");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(ahora);
        empresa = empresas.saveAndFlush(e);
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega");
        b.setDireccionExacta("Calle Test");
        b.setTelefono("00000000");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegas.saveAndFlush(b);
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-" + slug);
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categorias.saveAndFlush(c);
        Producto p = new Producto();
        p.setNombreProducto("Taza");
        p.setDescripcionCorta("x");
        p.setSku("SKU-" + slug);
        p.setPrecioVenta(5000);
        p.setPrecioCompra(2000);
        p.setStockActual(3);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(ahora);
        producto = productos.saveAndFlush(p);
    }

    @AfterEach
    void limpiar() {
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        pedidos.deleteAll();
        productos.deleteAll();
        categorias.deleteAll();
        bodegas.deleteAll();
        empresas.deleteAll();
    }

    @Test
    @DisplayName("Con la preparación iniciada y sin permiso del negocio: 409, código y el pedido no cambia")
    void preparacionSinPermiso() throws Exception {
        Long id = pedido(Constants.PEDIDO_EN_PREPARACION);
        cancelar(id, adminToken, "{\"estado\":\"CANCELADO\"}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.data.codigo").value("DEVOLUCION_NEGOCIO_NO_PERMITE"));
        assertThat(estado(id)).isEqualTo(Constants.PEDIDO_EN_PREPARACION);
    }

    @Test
    @DisplayName("La regla se fija al comprar: cambiar el producto después no altera el pedido")
    void reglaFijadaAlComprar() throws Exception {
        producto.setDevolucionEnPreparacion(true);
        producto = productos.saveAndFlush(producto);
        Long permitido = pedido(Constants.PEDIDO_EN_PREPARACION);
        producto.setDevolucionEnPreparacion(false);
        producto = productos.saveAndFlush(producto);
        Long bloqueado = pedido(Constants.PEDIDO_EN_PREPARACION);

        cancelar(permitido, adminToken, "{\"estado\":\"CANCELADO\"}").andExpect(status().isOk());
        cancelar(bloqueado, adminToken, "{\"estado\":\"CANCELADO\"}").andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Personalizado con la elaboración iniciada y retiro ya avisado: no se cancelan")
    void personalizadoYAvisado() throws Exception {
        Long avisado = pedido(Constants.PEDIDO_LISTO_RETIRO);
        cancelar(avisado, adminToken, "{\"estado\":\"CANCELADO\"}").andExpect(status().isConflict())
            .andExpect(jsonPath("$.data.codigo").value("DEVOLUCION_EN_ENTREGA"));
        producto.setEsPersonalizado(true);
        producto.setDevolucionEnPreparacion(true);
        producto = productos.saveAndFlush(producto);
        Long personalizado = pedido(Constants.PEDIDO_PREPARANDO);
        cancelar(personalizado, adminToken, "{\"estado\":\"CANCELADO\"}").andExpect(status().isConflict())
            .andExpect(jsonPath("$.data.codigo").value("DEVOLUCION_PERSONALIZADO_EN_ELABORACION"));
    }

    @Test
    @DisplayName("El detalle del pedido informa la regla y no la acepta desde afuera")
    void detalleInformaLaRegla() throws Exception {
        Long id = pedido(Constants.PEDIDO_EN_PREPARACION);
        mockMvc.perform(get("/api/pedidos/" + id).header("Authorization", userToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.devolucion.permitida").value(false))
            .andExpect(jsonPath("$.data.devolucion.motivo").value("NEGOCIO_NO_PERMITE"))
            .andExpect(jsonPath("$.data.items[0].reglaDevolucion").value("NO_PERMITIDA"));
        // POST /api/pedidos lee la entidad del cuerpo: la regla que mande el cliente se ignora.
        Pedido leido = json.readValue("{\"estadoPedido\":\"EN_PREPARACION\",\"devolucion\":{\"permitida\":true},"
            + "\"items\":[{\"cantidad\":1,\"reglaDevolucion\":\"PERMITIDA\"}]}", Pedido.class);
        assertThat(leido.getItems()).singleElement()
            .satisfies(i -> assertThat(i.getReglaDevolucion()).isNull());
        // Y aunque la línea la traiga puesta (ver pedido()), al guardar queda la del producto del catálogo.
        assertThat(jdbcTemplate.queryForList("SELECT regla_devolucion FROM hot_click_pedido_item_tb", String.class))
            .containsExactly("NO_PERMITIDA");
    }

    @Test
    @DisplayName("Forzar: solo ADMIN y con motivo; queda auditado")
    void forzar() throws Exception {
        Long id = pedido(Constants.PEDIDO_EN_PREPARACION);
        String forzado = "{\"estado\":\"CANCELADO\",\"forzar\":true,\"motivo\":\"Error del negocio\"}";
        mockMvc.perform(put("/api/pedidos/" + id + "/estado").contentType(MediaType.APPLICATION_JSON).content(forzado))
            .andExpect(status().isUnauthorized());
        cancelar(id, userToken, forzado).andExpect(status().isForbidden());
        cancelar(id, tokenPara(testUser, Constants.ROL_EMPRENDEDOR), forzado).andExpect(status().isForbidden());
        cancelar(id, adminToken, "{\"estado\":\"CANCELADO\",\"forzar\":true}").andExpect(status().isBadRequest());
        cancelar(id, adminToken, "{\"estado\":\"ENVIADO\",\"forzar\":true,\"motivo\":\"x\"}").andExpect(status().isBadRequest());
        assertThat(estado(id)).isEqualTo(Constants.PEDIDO_EN_PREPARACION);

        cancelar(id, adminToken, forzado).andExpect(status().isOk());
        assertThat(estado(id)).isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(auditado(id, "PEDIDO_CANCELACION_FORZADA")).singleElement().asString()
            .contains("Estado previo: EN_PREPARACION", "Error del negocio");
        assertThat(auditado(id, "PEDIDO_CAMBIO_ESTADO")).singleElement().asString()
            .contains("EN_PREPARACION → CANCELADO");
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT fk_id_empresa FROM hot_click_auditoria_admin_tb "
            + "WHERE entidad = 'PEDIDO' AND entidad_id = ?", Long.class, id)).containsExactly(empresa.getId());
    }

    @Test
    @DisplayName("Ni forzando se cancela un pedido ya enviado; la solicitud queda auditada aunque se revierta")
    void enviadoNiForzado() throws Exception {
        Long id = pedido(Constants.PEDIDO_ENVIADO);
        cancelar(id, adminToken, "{\"estado\":\"CANCELADO\",\"forzar\":true,\"motivo\":\"x\"}").andExpect(status().isBadRequest());
        assertThat(estado(id)).isEqualTo(Constants.PEDIDO_ENVIADO);
        assertThat(auditado(id, "PEDIDO_CANCELACION_FORZADA")).singleElement().asString().contains("Estado previo: ENVIADO");
        assertThat(auditado(id, "PEDIDO_CAMBIO_ESTADO")).isEmpty();
    }

    private List<String> auditado(Long pedidoId, String accion) {
        return jdbcTemplate.queryForList("SELECT detalle FROM hot_click_auditoria_admin_tb "
            + "WHERE accion = ? AND entidad_id = ?", String.class, accion, pedidoId);
    }

    @RepeatedTest(5)
    @DisplayName("Cancelar mientras el negocio inicia la preparación: nunca queda cancelado después de iniciarla")
    void carreraConPreparacion() throws Exception {
        Long id = pedido(Constants.PEDIDO_PAGADO);
        boolean[] r = competir(
            () -> pedidoService.cambiarEstado(id, Constants.PEDIDO_CANCELADO, null),
            () -> pedidoService.cambiarEstado(id, Constants.PEDIDO_EN_PREPARACION, null));
        assertThat(r[0]).isNotEqualTo(r[1]);
        assertThat(estado(id)).isEqualTo(r[0] ? Constants.PEDIDO_CANCELADO : Constants.PEDIDO_EN_PREPARACION);
    }

    @RepeatedTest(5)
    @DisplayName("Cancelar (permitido) mientras el negocio marca «en entrega»: gana una sola")
    void carreraConEntrega() throws Exception {
        producto.setDevolucionEnPreparacion(true);
        producto = productos.saveAndFlush(producto);
        Long id = pedido(Constants.PEDIDO_EN_PREPARACION);
        boolean[] r = competir(
            () -> pedidoService.cambiarEstado(id, Constants.PEDIDO_CANCELADO, null),
            () -> pedidoService.cambiarEstado(id, Constants.PEDIDO_LISTO_RETIRO, null));
        assertThat(r[0]).isNotEqualTo(r[1]);
        assertThat(estado(id)).isEqualTo(r[0] ? Constants.PEDIDO_CANCELADO : Constants.PEDIDO_LISTO_RETIRO);
    }

    private static boolean[] competir(Callable<Pedido> a, Callable<Pedido> b) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Boolean>> r = List.of(pool.submit(intento(salida, a)), pool.submit(intento(salida, b)));
            salida.countDown();
            return new boolean[] {r.get(0).get(30, TimeUnit.SECONDS), r.get(1).get(30, TimeUnit.SECONDS)};
        } finally {
            pool.shutdownNow();
        }
    }

    private static Callable<Boolean> intento(CountDownLatch salida, Callable<Pedido> accion) {
        return () -> {
            salida.await();
            try {
                accion.call();
                return true;
            } catch (RuntimeException rechazada) {
                return false;
            }
        };
    }

    private ResultActions cancelar(Long id, String token, String cuerpo) throws Exception {
        return mockMvc.perform(put("/api/pedidos/" + id + "/estado").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private String estado(Long id) {
        return pedidos.findById(id).orElseThrow().getEstadoPedido();
    }

    /** Pagado por la vía histórica sin Pago: la cancelación no depende de la pasarela. */
    private Long pedido(String estado) {
        Pedido p = new Pedido();
        p.setNumeroPedido("ORD-DEV-" + System.nanoTime() % 1_000_000_000);
        p.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        p.setEstadoPedido(estado);
        p.setOrigen("WEB");
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setSubtotal(5000);
        p.setTotalPedido(5000);
        p.setCostoTotalProductos(2000);
        p.setUtilidadBruta(3000);
        p.setMetodoPago("GIFT_CARD");
        p.setGiftCardCodigo("GC-TEST");
        p.setGiftCardMonto(5000);
        p.setMetodoEnvio(Constants.ENVIO_DOMICILIO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        PedidoItem item = new PedidoItem();
        item.setPedido(p);
        item.setProducto(producto);
        item.setCantidad(1);
        item.setPrecioUnitarioMomento(5000);
        item.setCostoUnitarioMomento(2000);
        item.setSubtotalItem(5000);
        item.setUtilidadItem(3000);
        item.setEstado(Constants.ESTADO_ACTIVO);
        item.setReglaDevolucion(PoliticaDevolucion.Regla.PERMITIDA); // la reemplaza la del producto al guardar
        p.setItems(new ArrayList<>(List.of(item)));
        return pedidos.saveAndFlush(p).getId();
    }
}
