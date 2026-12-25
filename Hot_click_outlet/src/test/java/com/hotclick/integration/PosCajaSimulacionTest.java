package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** ESC-2 / MAN-4: venta POS en efectivo de un emprendedor con producto propio. */
@DisplayName("POS | simulación de caja con datos PRUEBA QA (validaciones de entrada)")
class PosCajaSimulacionTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private TurnoCajaRepository turnoCajaRepository;

    private Empresa empresa;
    private Bodega bodega;
    private Producto producto;
    private String token;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresa = new Empresa();
        empresa.setNombreEmpresa("PRUEBA QA Caja");
        empresa.setSlug("prueba-qa-caja");
        empresa.setCorreoEmpresa("pos-qa@test.cr");
        empresa.setEstadoEmpresa("PENDIENTE");
        empresa.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(empresa);
        Usuario dueno = crearUsuario("pos-qa-dueno@test.cr", "PRUEBA QA Dueno", rolEmp);
        dueno.setEmpresa(empresa);
        dueno = usuarioRepository.saveAndFlush(dueno);
        token = "Bearer " + jwtUtil.generateToken(dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug());

        Categoria categoria = categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("Cat-Pos");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
        bodega = new Bodega();
        bodega.setNombreBodega("Despacho Pos");
        bodega.setDireccionExacta("Calle 1");
        bodega.setTelefono("00000006");
        bodega.setHorarioApertura(LocalTime.of(8, 0));
        bodega.setHorarioCierre(LocalTime.of(18, 0));
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(bodega);

        producto = new Producto();
        producto.setNombreProducto("PRUEBA QA Cable");
        producto.setSku("SKU-PRUEBA-QA");
        producto.setPrecioVenta(10000);
        producto.setPrecioCompra(7000);
        producto.setStockActual(5);
        producto.setStockMinimo(1);
        producto.setEstado(Constants.ESTADO_ACTIVO);
        producto.setCategoria(categoria);
        producto.setEmpresa(empresa);
        producto.setBodega(bodega);
        producto.setAdminCliente(adminUser);
        producto.setFechaCreacion(LocalDateTime.now());
        producto = productoRepository.saveAndFlush(producto);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        pedidoRepository.deleteAll();
        turnoCajaRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresaRegistro() != null)
            .forEach(u -> { u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private String venta(String metodo, Object recibido, int descuento, Long clienteId) {
        return String.format("{\"metodoPago\":\"%s\",\"montoRecibido\":%s,\"descuentoGlobal\":%d,"
            + "\"bodegaId\":%d,\"clienteId\":%s,\"items\":[{\"productoId\":%d,\"cantidad\":1,\"precioUnitario\":10000}]}",
            metodo, recibido, descuento, bodega.getId(), clienteId, producto.getId());
    }

    private org.springframework.test.web.servlet.ResultActions post(String url, String json) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
            .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private org.springframework.test.web.servlet.ResultActions put(String url, String json) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
            .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private int stock() {
        return productoRepository.findById(producto.getId()).orElseThrow().getStockActual();
    }

    @Test
    @DisplayName("Simulación completa: aperturas inválidas, venta, montos y descuentos límite, cliente ajeno y cierre con ₡0")
    void flujoCompletoDeCaja() throws Exception {
        // --- apertura inválida: 400 con código, nunca 500, y no queda turno ---
        for (String malo : new String[] {"-500", "\"abc\"", "\"zz\"", "9999999999", "2147483647", "10000001", "1.5"}) {
            post("/api/pos/caja/abrir", "{\"montoInicial\":" + malo + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.codigo").value("POS_MONTO_INICIAL_INVALIDO"));
        }
        assertThat(turnoCajaRepository.count()).isZero();

        // --- sin turno no se vende ---
        post("/api/pos/venta", venta("EFECTIVO", 10000, 0, null)).andExpect(status().isBadRequest());

        // --- apertura válida con fondo de ₡20.000 ---
        post("/api/pos/caja/abrir", "{\"montoInicial\":20000}").andExpect(status().isOk());
        assertThat(turnoCajaRepository.count()).isEqualTo(1);

        // --- F2-04: monto recibido menor al total → 400, stock intacto ---
        post("/api/pos/venta", venta("EFECTIVO", 5, 0, null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data.codigo").value("POS_MONTO_RECIBIDO_INSUFICIENTE"));
        post("/api/pos/venta", venta("EFECTIVO", -1, 0, null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data.codigo").value("POS_MONTO_RECIBIDO_INVALIDO"));
        assertThat(stock()).isEqualTo(5);
        assertThat(pedidoRepository.count()).isZero();

        // --- F2-05: descuento mayor al subtotal y negativo → 400, stock intacto ---
        post("/api/pos/venta", venta("EFECTIVO", 10000, 99999999, null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data.codigo").value("POS_DESCUENTO_INVALIDO"));
        post("/api/pos/venta", venta("EFECTIVO", 10000, -5, null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data.codigo").value("POS_DESCUENTO_INVALIDO"));
        assertThat(stock()).isEqualTo(5);

        // --- F2-07: cliente de otro negocio o inexistente → 404 ---
        Empresa otra = new Empresa();
        otra.setNombreEmpresa("PRUEBA QA Otro");
        otra.setSlug("prueba-qa-otro");
        otra.setCorreoEmpresa("otro-qa@test.cr");
        otra.setEstadoEmpresa("PENDIENTE");
        otra.setFechaRegistro(LocalDateTime.now());
        otra = empresaRepository.saveAndFlush(otra);
        Usuario ajeno = crearUsuario("cliente-ajeno-qa@test.cr", "PRUEBA QA Ajeno", obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1));
        ajeno.setEmpresaRegistro(otra);
        ajeno = usuarioRepository.saveAndFlush(ajeno);
        post("/api/pos/venta", venta("EFECTIVO", 10000, 0, ajeno.getId())).andExpect(status().isNotFound());
        post("/api/pos/venta", venta("EFECTIVO", 10000, 0, 987654L)).andExpect(status().isNotFound());
        Usuario propio = crearUsuario("cliente-propio-qa@test.cr", "PRUEBA QA Propio", obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1));
        propio.setEmpresaRegistro(empresa);
        propio = usuarioRepository.saveAndFlush(propio);
        assertThat(stock()).isEqualTo(5);

        // --- tarjeta/SINPE no van por caja directa (se cobran por el QR de la pasarela) ---
        post("/api/pos/venta", venta("SINPE", "null", 0, null)).andExpect(status().isBadRequest());
        post("/api/pos/venta", venta("TARJETA", "null", 0, null)).andExpect(status().isBadRequest());

        // --- ventas válidas: exacto, con vuelto, con cliente propio y con descuento del 100 % ---
        post("/api/pos/venta", venta("EFECTIVO", 10000, 0, null)).andExpect(status().isOk());
        post("/api/pos/venta", venta("EFECTIVO", 50000, 0, propio.getId())).andExpect(status().isOk());
        post("/api/pos/venta", venta("EFECTIVO", 9000, 1000, null)).andExpect(status().isOk());
        post("/api/pos/venta", venta("EFECTIVO", 0, 10000, null)).andExpect(status().isOk());
        assertThat(stock()).isEqualTo(1);
        assertThat(pedidoRepository.count()).isEqualTo(4);

        // --- cierre: monto negativo o texto → 400; el turno sigue abierto ---
        Long turnoId = turnoCajaRepository.findAll().get(0).getId();
        put("/api/pos/caja/" + turnoId + "/cerrar", "{\"montoDeclarado\":-1}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data.codigo").value("POS_MONTO_DECLARADO_INVALIDO"));
        put("/api/pos/caja/" + turnoId + "/cerrar", "{\"montoDeclarado\":\"abc\"}").andExpect(status().isBadRequest());
        assertThat(turnoCajaRepository.findById(turnoId).orElseThrow().getEstado()).isEqualTo("ABIERTO");

        // --- F2-12: cerrar declarando ₡0 es válido (queda faltante, pero el turno se cierra) ---
        put("/api/pos/caja/" + turnoId + "/cerrar", "{\"montoDeclarado\":0,\"notas\":\"PRUEBA QA sin efectivo\"}")
            .andExpect(status().isOk());
        TurnoCaja cerrado = turnoCajaRepository.findById(turnoId).orElseThrow();
        assertThat(cerrado.getEstado()).isEqualTo("CERRADO");
        assertThat(cerrado.getMontoInicial()).isEqualTo(20000);
        // 20.000 de fondo + 10.000 + 10.000 + 9.000 + 0 en efectivo
        assertThat(cerrado.getMontoCalculado()).isEqualTo(49000);
        assertThat(cerrado.getDiferencia()).isEqualTo(-49000);
    }
}
