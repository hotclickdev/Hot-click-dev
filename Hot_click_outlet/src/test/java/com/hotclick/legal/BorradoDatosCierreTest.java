package com.hotclick.legal;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoEntrega;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoEntregaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.utils.CedulaCr;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Cierre de cuenta con borrado de cédula y direcciones. Datos ficticios. */
@DisplayName("Cierre de cuenta: borrado de cédula y direcciones")
class BorradoDatosCierreTest {

    private static final String CEDULA = "100000009";

    private final PedidoRepository pedidos = mock(PedidoRepository.class);
    private final PedidoEntregaRepository entregas = mock(PedidoEntregaRepository.class);
    private final JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
        "jdbc:h2:mem:cierre_borrado;DB_CLOSE_DELAY=-1;MODE=PostgreSQL", "sa", ""));

    private Usuario titular;

    @BeforeEach
    void preparar() {
        titular = new Usuario();
        titular.setId(41L);
        titular.setIdentificacion(CEDULA);
        // Como la declara el esquema inicial: en mayúsculas y entre comillas.
        jdbc.execute("DROP TABLE IF EXISTS \"HOT_CLICK_USUARIO_DIRECCION_TB\"");
        jdbc.execute("DROP TABLE IF EXISTS hot_click_miembro_empresa_tb");
        jdbc.execute("CREATE TABLE \"HOT_CLICK_USUARIO_DIRECCION_TB\" (\"FK_ID_USUARIO\" BIGINT)");
        jdbc.execute("CREATE TABLE hot_click_miembro_empresa_tb (fk_id_usuario BIGINT, fk_id_empresa BIGINT)");
        jdbc.update("INSERT INTO \"HOT_CLICK_USUARIO_DIRECCION_TB\" VALUES (41), (99)");
        jdbc.execute("DROP TABLE IF EXISTS hot_click_rol_tb");
        jdbc.execute("DROP TABLE IF EXISTS hot_click_usuario_rol_tb");
        jdbc.execute("CREATE TABLE hot_click_rol_tb (id_rol BIGINT, nombre_rol VARCHAR(30))");
        jdbc.execute("CREATE TABLE hot_click_usuario_rol_tb (fk_id_usuario BIGINT, fk_id_rol BIGINT)");
        jdbc.update("INSERT INTO hot_click_rol_tb VALUES (1, 'ADMIN'), (2, 'EMPRENDEDOR'), (3, 'USUARIO_FINAL')");
    }

    @ParameterizedTest(name = "rol {0}, con negocio propio: {1}")
    @CsvSource({"1,true", "1,false", "2,false"})
    @DisplayName("soporte o vendedor sin negocio registrado: pudo cobrar ventas ajenas, así que ningún pedido se toca")
    void sinSaberDondeCobroNoTocaPedidos(long rol, boolean conNegocio) {
        jdbc.update("INSERT INTO hot_click_usuario_rol_tb VALUES (41, ?)", rol);
        if (conNegocio) titular.setEmpresa(negocio(7));
        Pedido cobrado = pedido(9, Constants.PEDIDO_PREPARANDO);
        cobrado.setEmpresa(negocio(9));
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(cobrado));

        borrado(true).aplicar(titular);

        assertThat(cobrado.getClienteTel()).isNotNull();
        assertThat(cobrado.getDireccionEntrega()).isNotNull();
        assertThat(cobrado.getReceptorFacturaIdentificacion()).isEqualTo(CEDULA);
        assertThat(titular.getIdentificacion()).isEqualTo("DEL-41");
        assertThat(direccionesGuardadas(41)).isZero();
    }

    @ParameterizedTest(name = "rol {0}")
    @CsvSource({"3,false", "2,true"})
    @DisplayName("comprador, o dueño con su negocio registrado: sus compras en otros negocios sí se limpian")
    void compradorYDuenoLimpianSusCompras(long rol, boolean conNegocio) {
        jdbc.update("INSERT INTO hot_click_usuario_rol_tb VALUES (41, ?)", rol);
        if (conNegocio) titular.setEmpresa(negocio(7));
        Pedido compra = pedido(10, Constants.PEDIDO_ENTREGADO);
        compra.setEmpresa(negocio(9));
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(compra));

        borrado(true).aplicar(titular);

        assertThat(compra.getDireccionEntrega()).isNull();
    }

    private static Empresa negocio(long id) {
        Empresa e = new Empresa();
        ReflectionTestUtils.setField(e, "id", id);
        return e;
    }

    private BorradoDatosCierre borrado(boolean activo) {
        return new BorradoDatosCierre(pedidos, entregas, jdbc, activo);
    }

    private static Pedido pedido(long id, String estado) {
        Pedido p = new Pedido();
        ReflectionTestUtils.setField(p, "id", id);
        ReflectionTestUtils.setField(p, "numeroPedido", "HC-" + id);
        ReflectionTestUtils.setField(p, "fechaPedido", LocalDateTime.now(Constants.ZONA_CR).minusDays(40));
        ReflectionTestUtils.setField(p, "totalPedido", 5000);
        p.setEstadoPedido(estado);
        p.setDireccionEntrega("200 m al norte");
        p.setDestinoProvincia("Heredia");
        p.setDestinoCanton("Barva");
        p.setNotas("portón rojo");
        p.setClienteNombre("Persona de Prueba");
        p.setClienteTel("8888-0000");
        p.setReceptorFactura("01", CEDULA, "Persona de Prueba", "prueba@example.com");
        return p;
    }

    private long direccionesGuardadas(long usuario) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM \"HOT_CLICK_USUARIO_DIRECCION_TB\" WHERE \"FK_ID_USUARIO\" = ?",
            Long.class, usuario);
    }

    @Test
    @DisplayName("las ventas de su negocio quedan a su nombre pero son de sus compradores: ni se borran ni frenan")
    void ventasDeSuNegocioNoSeTocan() {
        Pedido deSuCaja = pedido(6, Constants.PEDIDO_PREPARANDO);
        deSuCaja.setEmpresa(negocio(7));
        Pedido deOtroNegocioSuyo = pedido(7, Constants.PEDIDO_ENTREGADO);
        deOtroNegocioSuyo.setEmpresa(negocio(8));
        Pedido compraPropia = pedido(8, Constants.PEDIDO_ENTREGADO);
        compraPropia.setEmpresa(negocio(9));
        titular.setEmpresa(negocio(7));
        jdbc.update("INSERT INTO hot_click_miembro_empresa_tb VALUES (41, 8)");
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(deSuCaja, deOtroNegocioSuyo, compraPropia));

        borrado(true).aplicar(titular);

        assertThat(deSuCaja.getClienteTel()).isNotNull();
        assertThat(deOtroNegocioSuyo.getDireccionEntrega()).isNotNull();
        assertThat(compraPropia.getDireccionEntrega()).isNull();
    }

    @Test
    @DisplayName("apagado (por defecto) no toca cédula, pedidos ni direcciones")
    void apagadoNoBorraNada() {
        borrado(false).aplicar(titular);

        assertThat(titular.getIdentificacion()).isEqualTo(CEDULA);
        assertThat(direccionesGuardadas(41)).isEqualTo(1);
        verifyNoInteractions(pedidos, entregas);
    }

    @Test
    @DisplayName("encendido borra cédula y direcciones, y conserva montos y los datos de la factura pedida")
    void encendidoBorraYConservaLoFiscal() {
        Pedido entregado = pedido(1, Constants.PEDIDO_ENTREGADO);
        PedidoEntrega ubicacion = new PedidoEntrega();
        ubicacion.setDireccionTexto("200 m al norte");
        ubicacion.setUrlNormalizada("https://maps.example/x");
        ubicacion.setLat(9.9);
        ubicacion.setLng(-84.1);
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(entregado));
        when(entregas.findByPedidoIdIn(List.of(1L))).thenReturn(List.of(ubicacion));

        borrado(true).aplicar(titular);

        assertThat(titular.getIdentificacion()).isEqualTo("DEL-41");
        assertThat(CedulaCr.realONulo(titular.getIdentificacion())).isNull();
        assertThat(entregado.getDireccionEntrega()).isNull();
        assertThat(entregado.getDestinoProvincia()).isNull();
        assertThat(entregado.getDestinoCanton()).isNull();
        assertThat(entregado.getNotas()).isNull();
        assertThat(entregado.getClienteNombre()).isNull();
        assertThat(entregado.getClienteTel()).isNull();
        assertThat(ubicacion.getDireccionTexto()).isNull();
        assertThat(ubicacion.getUrlNormalizada()).isNull();
        assertThat(ubicacion.getLat()).isNull();
        assertThat(ubicacion.getLng()).isNull();
        assertThat(entregado.getTotalPedido()).isEqualTo(5000);
        assertThat(entregado.getReceptorFacturaIdentificacion()).isEqualTo(CEDULA);
        assertThat(direccionesGuardadas(41)).isZero();
        assertThat(direccionesGuardadas(99)).isEqualTo(1);
    }

    @Test
    @DisplayName("un pedido cancelado que nunca se facturó pierde también los datos del receptor")
    void canceladoSinFacturaPierdeElReceptor() {
        Pedido cancelado = pedido(2, Constants.PEDIDO_CANCELADO);
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(cancelado));

        borrado(true).aplicar(titular);

        assertThat(cancelado.getReceptorFacturaIdentificacion()).isNull();
    }

    @Test
    @DisplayName("con un pedido en curso no se borra nada y se dice cuál es")
    void conPedidoEnCursoNoBorra() {
        Pedido entregado = pedido(1, Constants.PEDIDO_ENTREGADO);
        Pedido enviado = pedido(3, Constants.PEDIDO_ENVIADO);
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(entregado, enviado));

        BorradoDatosCierre encendido = borrado(true);

        assertThatThrownBy(() -> encendido.aplicar(titular))
            .isInstanceOf(BorradoDatosCierre.PedidosEnCursoException.class)
            .hasMessageContaining("HC-3");
        assertThat(titular.getIdentificacion()).isEqualTo(CEDULA);
        assertThat(entregado.getDireccionEntrega()).isNotNull();
        assertThat(direccionesGuardadas(41)).isEqualTo(1);
    }

    @Test
    @DisplayName("un PENDIENTE reciente frena el cierre; uno abandonado hace semanas no")
    void pendienteRecienteFrenaYViejoNo() {
        Pedido viejo = pedido(4, Constants.PEDIDO_PENDIENTE);
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(viejo));
        borrado(true).aplicar(titular);
        assertThat(viejo.getDireccionEntrega()).isNull();

        Pedido reciente = pedido(5, Constants.PEDIDO_PENDIENTE);
        ReflectionTestUtils.setField(reciente, "fechaPedido", LocalDateTime.now(Constants.ZONA_CR).minusHours(1));
        when(pedidos.findByUsuarioFinalIdWithItems(41L)).thenReturn(List.of(reciente));
        BorradoDatosCierre encendido = borrado(true);

        assertThatThrownBy(() -> encendido.aplicar(titular))
            .isInstanceOf(BorradoDatosCierre.PedidosEnCursoException.class);
    }
}
