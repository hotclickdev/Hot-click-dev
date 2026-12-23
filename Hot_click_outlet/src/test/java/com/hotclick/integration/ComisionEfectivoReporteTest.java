package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.OrigenPedido;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.consola.ComisionEfectivoReporte;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.utils.Constants;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Comisión por efectivo: análisis de solo lectura")
class ComisionEfectivoReporteTest extends BaseIntegrationTest {

    private static final String RUTA = "/api/admin/consola/comision-efectivo";

    @Autowired private com.hotclick.service.AggregatorService aggregatorService;
    @Autowired private ComisionEfectivoReporte reporte;
    @Autowired private EntityManagerFactory emf;
    @MockitoSpyBean private ConfiguracionFiscalService configFiscal;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;

    private Empresa empresa;
    private Bodega bodega;
    private Producto producto;
    private int consecutivo;

    @BeforeEach
    void datos() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Efectivo Uno");
        e.setSlug("efectivo-uno");
        e.setCorreoEmpresa("efectivo@test.example");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Efectivo");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        c = categoriaRepository.saveAndFlush(c);
        Bodega b = new Bodega();
        b.setNombreBodega("Local");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000000");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);
        Producto p = new Producto();
        p.setNombreProducto("Taza");
        p.setDescripcionCorta("Cerámica");
        p.setSku("EFECTIVO-1");
        p.setPrecioVenta(11300);
        p.setPrecioCompra(5000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setPorcentajeIva(new BigDecimal("13.00"));
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(c);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        producto = productoRepository.saveAndFlush(p);
    }

    @AfterEach
    void limpiar() {
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("Suma caja y retiro en efectivo; deja fuera lo electrónico, anulado, de prueba, con mensajero y de otra fecha")
    void soloEfectivoRegistrado() throws Exception {
        venta(p -> { });
        venta(p -> { p.setDescuentoTotal(1295); p.setTotalPedido(10005); });
        venta(p -> p.setOrigen(OrigenPedido.ONLINE.codigo()));
        venta(p -> p.setMetodoPago("SINPE"));
        venta(p -> p.setEstadoPedido("ANULADO"));
        venta(p -> p.setEstadoPedido(Constants.PEDIDO_PENDIENTE));
        venta(p -> p.setEsPrueba(true));
        venta(p -> { p.setOrigen(OrigenPedido.ONLINE.codigo()); p.setMetodoEnvio("ENVIO_NORMAL_GAM"); });
        venta(p -> p.setFechaPedido(LocalDateTime.of(2026, 9, 30, 23, 59)));

        // Caja 11300 + 10005; retiro 11300. La comisión es la que se cobraría por cada venta con tarjeta.
        int caja = (int) (comisionTarjeta(11300, 0) + comisionTarjeta(10005, 0));
        int retiro = (int) comisionTarjeta(11300, 0);
        assertThat(retiro).isPositive();
        consultar()
            .andExpect(jsonPath("$.data.soloAnalisis").value(true))
            .andExpect(jsonPath("$.data.ventas").value(3))
            .andExpect(jsonPath("$.data.base").value(32605))
            .andExpect(jsonPath("$.data.comision").value(caja + retiro))
            .andExpect(jsonPath("$.data.lineas.length()").value(2))
            .andExpect(jsonPath("$.data.lineas[0].canal").value("CAJA"))
            .andExpect(jsonPath("$.data.lineas[0].ventas").value(2))
            .andExpect(jsonPath("$.data.lineas[0].comision").value(caja))
            .andExpect(jsonPath("$.data.lineas[1].canal").value("RETIRO"))
            .andExpect(jsonPath("$.data.lineas[1].comision").value(retiro));
    }

    @Test
    @DisplayName("Misma base y mismo porcentaje que la tarjeta: total menos envío, con el plan del negocio")
    void igualQueTarjeta() throws Exception {
        empresa.setRegimenIva("TRADICIONAL");
        empresaRepository.saveAndFlush(empresa);
        venta(p -> { p.setTotalPedido(13333); p.setCostoEnvio(2000); });
        var tarjeta = aggregatorService.liquidar(empresa.getId(), 13333, 2000).detalle();
        consultar()
            .andExpect(jsonPath("$.data.base").value(11333))
            .andExpect(jsonPath("$.data.lineas[0].porcentaje").value(tarjeta.porcentaje().doubleValue()))
            .andExpect(jsonPath("$.data.comision").value((int) tarjeta.resultado().totalComision()));
    }

    @Test
    @DisplayName("La cantidad de consultas no crece con los negocios y cada uno sale con su mismo porcentaje de tarjeta")
    void sinConsultaPorNegocio() {
        venta(p -> { });
        long conUno = consultasDelReporte();
        for (int i = 2; i <= 4; i++) {
            Empresa otra = otroNegocio(i);
            venta(p -> p.setEmpresa(otra));
        }
        assertThat(consultasDelReporte()).isEqualTo(conUno);
        assertThat(lineas(reporte)).hasSize(4).allSatisfy(l -> assertThat(l.porcentaje())
            .isEqualByComparingTo(aggregatorService.detalleParaEmpresa(l.empresaId(), 0).porcentaje()));
        // El negocio 2 está inscrito y verificado: no paga el extra, así que hay dos porcentajes distintos.
        assertThat(lineas(reporte).stream().map(ComisionEfectivoReporte.Linea::porcentaje).distinct()).hasSize(2);
    }

    @Test
    @DisplayName("Más importes distintos que el tope: se rechaza, no se recorta el total")
    void topeDeFilas() {
        venta(p -> { });
        venta(p -> p.setTotalPedido(10005));
        assertThat(lineas(new ComisionEfectivoReporte(jdbcTemplate, aggregatorService, 2))).hasSize(1);
        ComisionEfectivoReporte conTopeUno = new ComisionEfectivoReporte(jdbcTemplate, aggregatorService, 1);
        assertThatThrownBy(() -> lineas(conTopeUno))
            .isInstanceOf(ComisionEfectivoReporte.DemasiadasVentasException.class);
    }

    @SuppressWarnings("unchecked")
    private static List<ComisionEfectivoReporte.Linea> lineas(ComisionEfectivoReporte r) {
        return (List<ComisionEfectivoReporte.Linea>) r.periodo(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)).get("lineas");
    }

    /** Consultas que prepara Hibernate más las lecturas de la configuración fiscal (van por JdbcTemplate). */
    private long consultasDelReporte() {
        Statistics s = emf.unwrap(SessionFactory.class).getStatistics();
        boolean antes = s.isStatisticsEnabled();
        s.setStatisticsEnabled(true);
        s.clear();
        Mockito.clearInvocations(configFiscal);
        try {
            lineas(reporte);
            return s.getPrepareStatementCount() + Mockito.mockingDetails(configFiscal).getInvocations().size();
        } finally {
            s.setStatisticsEnabled(antes);
        }
    }

    private Empresa otroNegocio(int n) {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Efectivo " + n);
        e.setSlug("efectivo-" + n);
        if (n == 2) {
            e.setSituacionFiscal("INSCRITO");
            e.setFiscalVerificado(true);
        }
        e.setCorreoEmpresa("efectivo" + n + "@test.example");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private long comisionTarjeta(long total, long envio) {
        return aggregatorService.liquidar(empresa.getId(), total, envio).detalle().resultado().totalComision();
    }

    @Test
    @DisplayName("Un negocio de prueba no aparece y consultar no crea movimientos de billetera")
    void negocioDePruebaYSinEfectos() throws Exception {
        empresa.setEsPrueba(true);
        empresaRepository.saveAndFlush(empresa);
        venta(p -> { });
        Integer antes = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM hot_click_wallet_transaccion_tb", Integer.class);
        consultar().andExpect(jsonPath("$.data.ventas").value(0)).andExpect(jsonPath("$.data.comision").value(0));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM hot_click_wallet_transaccion_tb", Integer.class)).isEqualTo(antes);
    }

    @Test
    @DisplayName("Solo ADMIN: comprador 403, negocio 403, sin sesión 401; período inválido 400")
    void permisos() throws Exception {
        mockMvc.perform(get(RUTA)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(RUTA).header("Authorization", userToken)).andExpect(status().isForbidden());
        mockMvc.perform(get(RUTA).header("Authorization", tokenPara(testUser, Constants.ROL_EMPRENDEDOR)))
            .andExpect(status().isForbidden());
        mockMvc.perform(get(RUTA + "?desde=2026-10-31&hasta=2026-10-01").header("Authorization", adminToken))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get(RUTA + "?desde=2020-01-01&hasta=2026-10-01").header("Authorization", adminToken))
            .andExpect(status().isBadRequest());
    }

    private ResultActions consultar() throws Exception {
        return mockMvc.perform(get(RUTA + "?desde=2026-10-01&hasta=2026-10-31").header("Authorization", adminToken))
            .andExpect(status().isOk());
    }

    /** Venta de caja de ₡11.300 en efectivo, entregada el último minuto de octubre. */
    private void venta(Consumer<Pedido> cambio) {
        Pedido v = new Pedido();
        v.setNumeroPedido("POS-EFE-" + (++consecutivo));
        v.setFechaPedido(LocalDateTime.of(2026, 10, 31, 23, 59));
        v.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        v.setOrigen(OrigenPedido.POS.codigo());
        v.setBodega(bodega);
        v.setUsuarioFinal(testUser);
        v.setEmpresa(empresa);
        v.setSubtotal(11300);
        v.setTotalPedido(11300);
        v.setCostoTotalProductos(5000);
        v.setUtilidadBruta(6300);
        v.setMetodoPago("EFECTIVO");
        v.setMetodoEnvio(Constants.ENVIO_RETIRO);
        v.setCostoEnvio(0);
        v.setDescuentoTotal(0);
        v.setMontoImpuesto(0);
        v.setAplicaImpuesto(false);
        v.setEstado(Constants.ESTADO_ACTIVO);
        v.setItems(new ArrayList<>());
        PedidoItem item = new PedidoItem();
        item.setPedido(v);
        item.setProducto(producto);
        item.setCantidad(1);
        item.setPrecioUnitarioMomento(11300);
        item.setCostoUnitarioMomento(5000);
        item.setSubtotalItem(11300);
        item.setUtilidadItem(6300);
        item.setDescuentoAplicado(0);
        item.setEstado(Constants.ESTADO_ACTIVO);
        v.getItems().add(item);
        cambio.accept(v);
        pedidoRepository.saveAndFlush(v);
    }
}
