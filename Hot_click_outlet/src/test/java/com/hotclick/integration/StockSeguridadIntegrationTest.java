package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.PaqueteInventario;
import com.hotclick.model.PaqueteLinea;
import com.hotclick.model.Producto;
import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PaqueteInventarioRepository;
import com.hotclick.repository.PaqueteLineaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.VentaService;
import com.hotclick.service.inventario.InventarioPaqueteService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SEC-02: /api/stock sin sesion o con rol comprador no entra. */
@DisplayName("[SEC-02] /api/stock: anonimo 401, comprador 403")
class StockSeguridadIntegrationTest extends BaseIntegrationTest {

    @Autowired private VentaService ventaService;
    @Autowired private InventarioPaqueteService paquetes;
    @MockitoSpyBean private ProductoRepository productoRepository;
    @Autowired private PaqueteInventarioRepository paqueteRepository;
    @Autowired private PaqueteLineaRepository lineaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;

    @Test
    void anonimo_401() throws Exception {
        mockMvc.perform(get("/api/stock/movimientos/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/stock/ajuste-entrada/1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"cantidad\":5}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void comprador_403() throws Exception {
        mockMvc.perform(get("/api/stock/movimientos/1").header("Authorization", userToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/stock/ajuste-entrada/1").header("Authorization", userToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"cantidad\":5}"))
            .andExpect(status().isForbidden());
    }

    // ── Concurrencia venta vs. asignación de paquete (G0045184) ──────────────

    private Empresa empresa;
    private Categoria categoria;
    private Bodega bodega;

    @BeforeEach
    void datosPaquete() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("stock-pkg-bloqueo");
        e.setSlug("stock-pkg-bloqueo");
        e.setCorreoEmpresa("stock-pkg-bloqueo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Stock-Pkg-Bloqueo");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Stock Pkg Bloqueo");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);
    }

    @AfterEach
    void limpiarPaquete() {
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        jdbcTemplate.update("DELETE FROM hot_click_paquete_linea_tb");
        jdbcTemplate.update("DELETE FROM hot_click_paquete_inventario_tb");
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    private Long producto(String nombre, String barcode, int stock) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("PKG-" + nombre);
        p.setBarcode(barcode);
        p.setPrecioVenta(1500);
        p.setPrecioCompra(500);
        p.setStockActual(stock);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p).getId();
    }

    /** Paquete CERRADO con una línea LISTO del mismo barcode (qty unidades) listo para asignar. */
    private Long paqueteCerrado(String barcode, int qty) {
        PaqueteInventario pkg = new PaqueteInventario();
        pkg.setCodigo("PKG-TEST-" + barcode);
        pkg.setEstado(PaqueteInventario.ESTADO_CERRADO);
        pkg.setEmpresa(empresa);
        pkg = paqueteRepository.saveAndFlush(pkg);

        PaqueteLinea linea = new PaqueteLinea();
        linea.setPaquete(pkg);
        linea.setBarcode(barcode);
        linea.setNombre("Linea " + barcode);
        linea.setPrecioCompra(500);
        linea.setPrecioVenta(1500);
        linea.setStock(qty);
        linea.setEstado(PaqueteLinea.ESTADO_LISTO);
        lineaRepository.saveAndFlush(linea);
        return pkg.getId();
    }

    @Test
    @DisplayName("venta concurrente + asignación de paquete sobre el mismo barcode: la venta no se pierde y el stock final es correcto")
    void ventaConAsignacionPaquete_mismoBarcode_stockFinalCorrecto() throws Exception {
        String barcode = "7501234567890";
        // 1 unidad en bodega + 5 del paquete; se vende 1 => final 5.
        Long productoId = producto("Taza", barcode, 1);
        Long paqueteId = paqueteCerrado(barcode, 5);

        // La venta avisa al commit; la asignación se detiene entre la lectura del producto y ajustarEntrada.
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(2);
        doAnswer(inv -> {
            Object leido = HilosEnParalelo.real(inv);
            cita.esperar();
            return leido;
        }).when(productoRepository).findByEmpresaIdAndBarcodeForUpdate(anyLong(), anyString());

        Callable<?> venta = () -> {
            VentaRequestDTO dto = new VentaRequestDTO();
            dto.setBodegaId(bodega.getId());
            dto.setMetodoPago("EFECTIVO");
            List<VentaRequestDTO.ItemVentaDTO> items = new ArrayList<>();
            VentaRequestDTO.ItemVentaDTO i = new VentaRequestDTO.ItemVentaDTO();
            i.setProductoId(productoId);
            i.setCantidad(1);
            items.add(i);
            dto.setItems(items);
            Long pedidoId = ventaService.crearVenta(dto, adminUser.getCorreo(), empresa.getId()).getId();
            cita.esperar();
            return pedidoId;
        };
        Callable<?> asignar = () -> paquetes.asignar(paqueteId, empresa.getId(), adminUser.getCorreo());

        List<Object> r = HilosEnParalelo.correr(List.<Callable<?>>of(venta, asignar));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(2);
        assertThat(HilosEnParalelo.de(r, Exception.class)).as("resultados %s", r).isZero();
        // La venta descontó 1 y el paquete entró 5: el stock final refleja los dos movimientos.
        assertThat(productoRepository.findById(productoId).orElseThrow().getStockActual())
            .as("stock final producto %s", productoId).isEqualTo(5);
        assertThat(lineaRepository.findByPaqueteIdAndBarcode(paqueteId, barcode).orElseThrow().getProductoId())
            .as("línea vinculada al producto existente").isEqualTo(productoId);
    }
}
