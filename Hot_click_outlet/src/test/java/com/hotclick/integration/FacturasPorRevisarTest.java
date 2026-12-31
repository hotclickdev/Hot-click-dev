package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.ArrayList;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Lista de comprobantes vigentes cuya venta se canceló, anuló o devolvió. */
@DisplayName("Comprobantes por revisar")
class FacturasPorRevisarTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CompraRepository compraRepository;
    @Autowired private ComprobanteFiscalRepository comprobanteRepository;

    private Empresa empresa;
    private Bodega bodega;

    @BeforeEach
    void setUp() {
        empresa = crearEmpresa();
        bodega = crearBodega();
    }

    @AfterEach
    void tearDown() {
        comprobanteRepository.deleteAll();
        pedidoRepository.deleteAll();
        compraRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("Lista la venta anulada y la compra con un paquete cancelado; no las vigentes ni las rechazadas")
    void listaSoloComprobantesDeVentasSinEfecto() throws Exception {
        comprobante("POR-REVISAR-ANULADO", ComprobanteFiscal.ESTADO_ACEPTADO,
            pedido("PR-1", "ANULADO", null, 0), null);

        Compra conCancelado = compra("PR-COMPRA-A");
        pedido("PR-2", Constants.PEDIDO_CANCELADO, conCancelado, 1);
        pedido("PR-3", Constants.PEDIDO_PAGADO, conCancelado, 2);
        comprobante("POR-REVISAR-COMPRA", ComprobanteFiscal.ESTADO_ENVIADO, null, conCancelado);

        Compra vigente = compra("PR-COMPRA-B");
        pedido("PR-4", Constants.PEDIDO_PAGADO, vigente, 1);
        comprobante("COMPRA-VIGENTE", ComprobanteFiscal.ESTADO_ACEPTADO, null, vigente);

        comprobante("PEDIDO-VIGENTE", ComprobanteFiscal.ESTADO_ACEPTADO,
            pedido("PR-5", Constants.PEDIDO_PAGADO, null, 0), null);
        comprobante("RECHAZADO-CANCELADO", ComprobanteFiscal.ESTADO_RECHAZADO,
            pedido("PR-6", Constants.PEDIDO_CANCELADO, null, 0), null);

        mockMvc.perform(get("/api/facturas/por-revisar").param("size", "50")
                .header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].comprobante.claveNumerica",
                containsInAnyOrder("POR-REVISAR-ANULADO", "POR-REVISAR-COMPRA")));
    }

    @Test
    @DisplayName("Un comprador no puede ver la lista")
    void compradorDenegado() throws Exception {
        mockMvc.perform(get("/api/facturas/por-revisar").header("Authorization", userToken))
            .andExpect(status().isForbidden());
    }

    private void comprobante(String clave, String estado, Pedido pedido, Compra compra) {
        ComprobanteFiscal cf = new ComprobanteFiscal();
        cf.setEmpresa(empresa);
        cf.setPedido(pedido);
        cf.setCompra(compra);
        cf.setTipo(ComprobanteFiscal.TIPO_TIQUETE);
        cf.setClaveNumerica(clave);
        cf.setEstado(estado);
        comprobanteRepository.saveAndFlush(cf);
    }

    private Empresa crearEmpresa() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Revisión SA");
        e.setSlug("revision-comprobantes-test");
        e.setCorreoEmpresa("revision@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Bodega crearBodega() {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega revisión");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000010");
        b.setProvincia("San José");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Compra compra(String numero) {
        Compra c = new Compra();
        c.setNumeroCompra(numero);
        c.setFechaCompra(LocalDateTime.now());
        c.setTotalCompra(30000);
        c.setCantidadPaquetes(2);
        c.setMetodoPago("SINPE");
        c.setUsuarioFinal(testUser);
        c.setEstado(Constants.ESTADO_ACTIVO);
        return compraRepository.saveAndFlush(c);
    }

    private Pedido pedido(String numero, String estado, Compra compra, int paquete) {
        Pedido p = new Pedido();
        p.setNumeroPedido(numero);
        p.setFechaPedido(LocalDateTime.now());
        p.setEstadoPedido(estado);
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setCompra(compra);
        p.setNumeroPaquete(compra != null ? paquete : null);
        p.setSubtotal(15000);
        p.setTotalPedido(15000);
        p.setCostoTotalProductos(10000);
        p.setUtilidadBruta(5000);
        p.setMetodoPago("SINPE");
        p.setMetodoEnvio(Constants.ENVIO_DOMICILIO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setItems(new ArrayList<>());
        return pedidoRepository.saveAndFlush(p);
    }
}
