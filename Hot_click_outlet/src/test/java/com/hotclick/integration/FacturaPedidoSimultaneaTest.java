package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.model.Pedido;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** QA 2026-12-22 (F11): tocar varias veces «Pedir factura» creaba una sola obligación, pero alguna respuesta era 500. */
@DisplayName("Pedir la factura varias veces a la vez es idempotente")
class FacturaPedidoSimultaneaTest extends BaseIntegrationTest {

    private static final int HILOS = 5;

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private ObligacionFacturaPedidoRepository obligaciones;
    @MockitoBean private ConfiguracionFiscalService config;
    @MockitoBean private AuditoriaAdminRegistroService auditoria;

    private Pedido pedido;

    @BeforeEach
    void preparar() {
        // El índice único vive en la migración V299; en H2 el esquema lo arma Hibernate y no lo trae.
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_obligacion_factura_pedido "
            + "ON hot_click_obligacion_factura_tb (fk_id_pedido)");
        when(config.facturaRecargoActivo()).thenReturn(true);
        Empresa e = new Empresa();
        e.setNombreEmpresa("Tienda Factura");
        e.setSlug("tienda-factura-test");
        e.setCorreoEmpresa("tienda.factura@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        pedido = crearPedido(empresaRepository.saveAndFlush(e));
    }

    @AfterEach
    void limpiar() {
        obligaciones.deleteAll();
        pedidoRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    private int pedir() throws Exception {
        return mockMvc.perform(post("/api/comprador/pedidos/" + pedido.getId() + "/factura")
                .header("Authorization", userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"cedula\":\"000000000\",\"nombre\":\"Persona Prueba\",\"correo\":\"persona@example.com\"}"))
            .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("5 solicitudes simultáneas: todas 200, una sola obligación y un solo registro de auditoría")
    void simultaneas() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(HILOS);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Integer>> pendientes = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) {
            pendientes.add(pool.submit(() -> {
                salida.await(10, TimeUnit.SECONDS);
                return pedir();
            }));
        }
        salida.countDown();
        List<Integer> estados = new ArrayList<>();
        for (Future<Integer> f : pendientes) estados.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertThat(estados).hasSize(HILOS).containsOnly(200);
        assertThat(obligaciones.count()).isEqualTo(1);
        verify(auditoria, times(1)).registrar(eq("FACTURA_PEDIDO_SOLICITADA"), any(), any(), any(), any());
    }

    @Test
    @DisplayName("El alta atómica guarda los datos y la segunda devuelve 0 sin tocar la primera")
    void altaAtomica() throws Exception {
        assertThat(pedir()).isEqualTo(200);
        ObligacionFacturaPedido o = obligaciones.findByPedidoId(pedido.getId()).orElseThrow();
        assertThat(o.getReceptorNombre()).isEqualTo("Persona Prueba");
        assertThat(o.getEstado()).isEqualTo(ObligacionFacturaPedido.PENDIENTE_EMISION_HOTCLICK);
        assertThat(o.getFechaLimite()).isAfter(o.getSolicitadaEn());
        assertThat(o.getVersion()).isZero();

        assertThat(pedir()).isEqualTo(200);
        assertThat(obligaciones.count()).isEqualTo(1);
    }

    private Pedido crearPedido(Empresa empresa) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Factura");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000010");
        b.setProvincia("Cartago");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        Pedido p = new Pedido();
        p.setBodega(bodegaRepository.saveAndFlush(b));
        p.setNumeroPedido("ORD-FACT-1");
        p.setFechaPedido(LocalDateTime.now());
        p.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        p.setFechaEntregaReal(LocalDate.now(Constants.ZONA_CR));
        p.setUsuarioFinal(testUser);
        p.setEmpresa(empresa);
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
