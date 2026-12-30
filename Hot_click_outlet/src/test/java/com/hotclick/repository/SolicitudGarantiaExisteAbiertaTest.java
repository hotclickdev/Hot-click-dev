package com.hotclick.repository;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.model.SolicitudGarantia;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deuda de la revisión del PR #1233: la consulta JPQL real de {@code existeAbierta} contra H2
 * (los tests del controlador la stubbean con Mockito, así que nunca se ejecuta). Cubre estados
 * abiertos/resueltos, {@code estadoRegistro = 0} y {@code pedidoId} nulo vs no nulo.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=" + SolicitudGarantiaExisteAbiertaTest.URL)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("existeAbierta: consulta JPQL real (H2)")
class SolicitudGarantiaExisteAbiertaTest {

    static final String URL =
        "jdbc:h2:mem:garantia_existe_abierta;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";

    @Autowired SolicitudGarantiaRepository solicitudes;
    @Autowired UsuarioRepository usuarios;
    @Autowired ProductoRepository productos;
    @Autowired BodegaRepository bodegas;
    @Autowired CategoriaRepository categorias;
    @Autowired PedidoRepository pedidos;

    /** Contador para los únicos (identificación, correo, numeroPedido) dentro de cada test. */
    private int secuencia;

    @Test
    @DisplayName("PENDIENTE del mismo usuario, producto y pedido → true")
    void pendienteMismoPedidoTrue() {
        Sembrado s = sembrar("PENDIENTE", 1);

        assertThat(solicitudes.existeAbierta(s.usuario().getId(), s.producto().getId(), s.pedido().getId()))
            .isTrue();
    }

    @Test
    @DisplayName("EN_REVISION también cuenta como abierta")
    void enRevisionTrue() {
        Sembrado s = sembrar("EN_REVISION", 1);

        assertThat(solicitudes.existeAbierta(s.usuario().getId(), s.producto().getId(), s.pedido().getId()))
            .isTrue();
    }

    @Test
    @DisplayName("RESUELTA ya no bloquea una nueva solicitud")
    void resueltaFalse() {
        Sembrado s = sembrar("RESUELTA", 1);

        assertThat(solicitudes.existeAbierta(s.usuario().getId(), s.producto().getId(), s.pedido().getId()))
            .isFalse();
    }

    @Test
    @DisplayName("estadoRegistro = 0 (borrada) no cuenta")
    void borradaFalse() {
        Sembrado s = sembrar("PENDIENTE", 0);

        assertThat(solicitudes.existeAbierta(s.usuario().getId(), s.producto().getId(), s.pedido().getId()))
            .isFalse();
    }

    @Test
    @DisplayName("abierta con pedido A: consultar con pedido B no la ve")
    void pedidoDistintoFalse() {
        Sembrado s = sembrar("PENDIENTE", 1);
        Pedido otro = pedidos.saveAndFlush(pedido(s.usuario()));

        assertThat(solicitudes.existeAbierta(
            s.usuario().getId(), s.producto().getId(), otro.getId())).isFalse();
    }

    @Test
    @DisplayName("abierta con pedido: consultar sin pedido (null) no la ve; abierta sin pedido sí")
    void pedidoNulo() {
        Sembrado s = sembrar("PENDIENTE", 1);

        assertThat(solicitudes.existeAbierta(s.usuario().getId(), s.producto().getId(), null)).isFalse();

        solicitudes.saveAndFlush(solicitud(
            s.usuario(), s.producto(), null, "PENDIENTE", 1));
        assertThat(solicitudes.existeAbierta(s.usuario().getId(), s.producto().getId(), null)).isTrue();
    }

    @Test
    @DisplayName("otro usuario u otro producto no bloquean")
    void otroUsuarioOProductoFalse() {
        Sembrado s = sembrar("PENDIENTE", 1);
        Usuario otro = usuarios.saveAndFlush(usuario());

        assertThat(solicitudes.existeAbierta(otro.getId(), s.producto().getId(), s.pedido().getId())).isFalse();
        assertThat(solicitudes.existeAbierta(s.usuario().getId(), 99999L, s.pedido().getId())).isFalse();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private record Sembrado(Usuario usuario, Producto producto, Pedido pedido) { }

    /** Siembra usuario + producto + pedido + solicitud con el estado y registro dados. */
    private Sembrado sembrar(String estado, int estadoRegistro) {
        Usuario u = usuarios.saveAndFlush(usuario());
        Producto p = productos.saveAndFlush(producto(u));
        Pedido pd = pedidos.saveAndFlush(pedido(u));
        solicitudes.saveAndFlush(solicitud(u, p, pd, estado, estadoRegistro));
        return new Sembrado(u, p, pd);
    }

    private SolicitudGarantia solicitud(Usuario u, Producto p, Pedido pedido, String estado, int estadoRegistro) {
        SolicitudGarantia s = new SolicitudGarantia();
        s.setUsuario(u);
        s.setProducto(p);
        s.setPedido(pedido);
        s.setDescripcion("No enciende");
        s.setEstado(estado);
        s.setEstadoRegistro(estadoRegistro);
        return s;
    }

    private Usuario usuario() {
        int n = ++secuencia;
        Usuario u = new Usuario();
        u.setIdentificacion("1-1111-" + String.format("%04d", n));
        u.setNombre("Comprador");
        u.setApellidoPaterno("Prueba");
        u.setCorreo("comprador" + n + "@example.test");
        u.setTelefono("8888-88" + String.format("%02d", n));
        u.setContrasenaHash("hash");
        return u;
    }

    private Producto producto(Usuario admin) {
        Bodega b = bodegas.saveAndFlush(bodega(admin));
        Categoria c = categorias.saveAndFlush(categoria(admin));
        Producto p = new Producto();
        p.setNombreProducto("Producto garantía");
        p.setPrecioCompra(1000);
        p.setPrecioVenta(2000);
        p.setBodega(b);
        p.setCategoria(c);
        p.setAdminCliente(admin);
        return p;
    }

    private Bodega bodega(Usuario admin) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega test");
        b.setDireccionExacta("San José");
        b.setTelefono("8888-0000");
        b.setAdminCliente(admin);
        return b;
    }

    private Categoria categoria(Usuario admin) {
        Categoria c = new Categoria();
        c.setNombreCategoria("Categoria test");
        c.setAdminCliente(admin);
        return c;
    }

    private Pedido pedido(Usuario u) {
        Bodega b = bodegas.findAll().stream().findFirst().orElseThrow();
        Pedido p = new Pedido();
        p.setNumeroPedido("PED-" + (++secuencia));
        p.setSubtotal(1000);
        p.setTotalPedido(1000);
        p.setCostoTotalProductos(500);
        p.setUtilidadBruta(500);
        p.setMetodoPago("ONVO");
        p.setMetodoEnvio("CORREO");
        p.setUsuarioFinal(u);
        p.setBodega(b);
        return p;
    }
}
