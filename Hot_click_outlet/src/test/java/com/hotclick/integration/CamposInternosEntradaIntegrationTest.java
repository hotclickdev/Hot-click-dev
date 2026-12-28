package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.service.pedido.PedidoManualFactory;
import com.hotclick.utils.Constants;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** El cuerpo de la petición solo fija los datos que la persona captura; lo interno lo decide el servidor. */
@DisplayName("Entradas: send-verification y POST /api/pedidos ignoran campos internos")
class CamposInternosEntradaIntegrationTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PedidoItemRepository pedidoItemRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private CodigoOtpRepository codigoOtpRepository;
    @Autowired private TipoOtpRepository tipoOtpRepository;

    private Empresa empA, empB;
    private Producto prodA;
    private Bodega bodA, bodB;
    private Usuario cliA;
    private Categoria categoria;
    private String tokenA;

    @BeforeEach
    void setUp() {
        tipoOtpRepository.findByNombre(Constants.OTP_TIPO_REGISTRO).orElseGet(() -> {
            TipoOtp t = new TipoOtp();
            t.setNombre(Constants.OTP_TIPO_REGISTRO);
            t.setTiempoExpiracionSeg(300); t.setLongitudCodigo(6); t.setEstado(1);
            return tipoOtpRepository.saveAndFlush(t);
        });
        empA = empresa("Entradas A", "entradas-a");
        empB = empresa("Entradas B", "entradas-b");
        categoria = new Categoria();
        categoria.setNombreCategoria("Cat-Entradas");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);
        bodA = bodega(empA);
        bodB = bodega(empB);
        prodA = producto(empA, bodA);
        cliA = crearUsuario("entradas-cli@test.cr", "Cli A", obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1));
        cliA.setEmpresaRegistro(empA);
        cliA = usuarioRepository.saveAndFlush(cliA);
        Usuario vend = crearUsuario("entradas-vend@test.cr", "Vend", obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        vend.setEmpresa(empA);
        vend = usuarioRepository.saveAndFlush(vend);
        tokenA = "Bearer " + jwtUtil.generateToken(vend.getCorreo(), vend.getId(), Constants.ROL_EMPRENDEDOR, empA.getId(), empA.getSlug());
    }

    @AfterEach
    void tearDown() {
        codigoOtpRepository.deleteAll();
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.delete(categoria);
        usuarioRepository.findAll().forEach(u -> { u.setEmpresaRegistro(null); u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("send-verification: crea la cuenta con lo que manda el formulario y descarta los campos internos")
    void altaDescartaCamposInternos() throws Exception {
        String json = "{\"identificacion\":\"109990888\",\"nombre\":\"Ana\",\"apellidoPaterno\":\"Mora\",\"apellidoMaterno\":\"Solis\","
            + "\"correo\":\"entradas-alta@example.test\",\"telefono\":\"88880000\",\"contrasenaHash\":\"Segura123\",\"declaraMayoriaEdad\":true,"
            + "\"clerkUserId\":\"user_de_otra_persona\",\"saldoCredito\":500000,\"limiteCredito\":500000,\"puntosFidelidad\":9999,"
            + "\"segmento\":\"VIP\",\"notasInternas\":\"x\",\"totalComprasHist\":123,\"numPedidosHist\":45,"
            + "\"twoFactorEnabled\":true,\"twoFactorMethods\":\"TOTP\",\"motivoEliminacion\":\"ADMIN\","
            + "\"fotoPerfilUrl\":\"https://example.test/x.png\",\"estado\":1}";

        long usuariosAntes = usuarioRepository.count();
        var res = mockMvc.perform(post("/api/auth/send-verification").contentType(MediaType.APPLICATION_JSON).content(json))
            .andReturn().getResponse();

        assertThat(res.getStatus()).isEqualTo(200);
        Usuario u = usuarioRepository.findByCorreo("entradas-alta@example.test").orElseThrow();
        assertThat(usuarioRepository.count()).isEqualTo(usuariosAntes + 1);
        assertThat(u.getId()).isNotEqualTo(testUser.getId()).isNotEqualTo(adminUser.getId()).isNotEqualTo(cliA.getId());
        assertThat(codigoOtpRepository.count()).isEqualTo(1);
        assertThat(u.getIdentificacion()).isEqualTo("109990888");
        assertThat(u.getApellidoMaterno()).isEqualTo("Solis");
        assertThat(u.getTelefono()).isEqualTo("88880000");
        assertThat(passwordEncoder.matches("Segura123", u.getContrasenaHash())).isTrue();
        assertThat(u.getEstado()).isEqualTo(Constants.ESTADO_PENDIENTE);
        assertThat(u.getClerkUserId()).isNull();
        assertThat(u.getSaldoCredito()).isZero();
        assertThat(u.getLimiteCredito()).isZero();
        assertThat(u.getPuntosFidelidad()).isZero();
        assertThat(u.getSegmento()).isNull();
        assertThat(u.getNotasInternas()).isNull();
        assertThat(u.getTotalComprasHist()).isZero();
        assertThat(u.getNumPedidosHist()).isZero();
        assertThat(u.getTwoFactorEnabled()).isFalse();
        assertThat(u.getTwoFactorMethods()).isNull();
        assertThat(u.getMotivoEliminacion()).isNull();
        assertThat(u.getFotoPerfilUrl()).isNull();
    }

    @Test
    @DisplayName("POST /api/pedidos: conserva lo capturado y descarta los campos que escribe el servidor")
    void pedidoDescartaCamposInternos() throws Exception {
        String extra = ",\"grupoPago\":\"GRP-AJENO\",\"stockDescontadoEn\":\"2026-01-01T00:00:00\","
            + "\"stockReservadoEn\":\"2026-01-01T00:00:00\",\"stockRepuestoEn\":\"2026-01-01T00:00:00\","
            + "\"recibidoConfirmadoEn\":\"2026-01-01T00:00:00\",\"fechaEntregaReal\":\"2026-01-01\","
            + "\"notificaciones\":\"[1]\",\"montoImpuesto\":999,\"aplicaImpuesto\":true,\"margenGananciaPedido\":99,"
            + "\"envioZona\":\"GAM\",\"envioMontoZona\":1,\"resolucionOperador\":\"REEMBOLSO\",\"resolucionNota\":\"x\","
            + "\"facturaGenerada\":true,\"facturaEnviadaWhatsapp\":true,\"numeroGuia\":\"G1\","
            + "\"urlTracking\":\"https://example.test/t\",\"mesaNombre\":\"Mesa 1\","
            + "\"notas\":\"sin bolsa\",\"clienteNombre\":\"Cli\",\"clienteTel\":\"88881111\",\"direccionEntrega\":\"Frente al parque\","
            + "\"costoEnvio\":500";

        assertThat(crear(cliA.getId(), bodA.getId(), extra)).isEqualTo(200);

        Pedido p = pedidoRepository.findAll().get(0);
        assertThat(p.getNotas()).isEqualTo("sin bolsa");
        assertThat(p.getClienteNombre()).isEqualTo("Cli");
        assertThat(p.getClienteTel()).isEqualTo("88881111");
        assertThat(p.getDireccionEntrega()).isEqualTo("Frente al parque");
        assertThat(p.getCostoEnvio()).isEqualTo(500);
        assertThat(p.getTotalPedido()).isEqualTo(2500);
        assertThat(p.getGrupoPago()).isNull();
        assertThat(p.getStockDescontadoEn()).isNull();
        assertThat(p.getStockReservadoEn()).isNull();
        assertThat(p.getStockRepuestoEn()).isNull();
        assertThat(p.getRecibidoConfirmadoEn()).isNull();
        assertThat(p.getFechaEntregaReal()).isNull();
        assertThat(p.getNotificaciones()).isEqualTo("[]");
        assertThat(p.getMontoImpuesto()).isZero();
        assertThat(p.getAplicaImpuesto()).isFalse();
        assertThat(p.getMargenGananciaPedido()).isNull();
        assertThat(p.getEnvioZona()).isNull();
        assertThat(p.getEnvioMontoZona()).isNull();
        assertThat(p.getResolucionOperador()).isNull();
        assertThat(p.getResolucionNota()).isNull();
        assertThat(p.getFacturaGenerada()).isFalse();
        assertThat(p.getFacturaEnviadaWhatsapp()).isFalse();
        assertThat(p.getNumeroGuia()).isNull();
        assertThat(p.getUrlTracking()).isNull();
        assertThat(p.getMesaNombre()).isNull();
    }

    @Test
    @DisplayName("POST /api/pedidos: un usuario que no es cliente del negocio se rechaza sin devolver sus datos")
    void pedidoConClienteAjeno() throws Exception {
        var res = mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo(testUser.getId(), bodA.getId(), ""))).andReturn().getResponse();

        assertThat(res.getStatus()).isEqualTo(404);
        assertThat((String) JsonPath.read(res.getContentAsString(), "$.message")).isEqualTo(PedidoManualFactory.MSG_CLIENTE);
        assertThat(res.getContentAsString()).doesNotContain(testUser.getCorreo());
        assertThat(pedidoRepository.count()).isZero();
    }

    @Test
    @DisplayName("POST /api/pedidos: la bodega de otro negocio se rechaza con 404")
    void pedidoConBodegaAjena() throws Exception {
        var res = mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo(cliA.getId(), bodB.getId(), ""))).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(404);
        assertThat((String) JsonPath.read(res.getContentAsString(), "$.message")).isEqualTo("Bodega no encontrada");
        assertThat(pedidoRepository.count()).isZero();
    }

    @Test
    @DisplayName("POST /api/pedidos: producto de otra bodega del mismo negocio se rechaza")
    void pedidoConProductoDeOtraBodega() throws Exception {
        Bodega otraBodega = bodega(empA, "Bodega A2");
        var res = mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo(cliA.getId(), otraBodega.getId(), ""))).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat((String) JsonPath.read(res.getContentAsString(), "$.message"))
            .isEqualTo("El producto no pertenece a la bodega del pedido");
        assertThat(pedidoRepository.count()).isZero();
    }

    @Test
    @DisplayName("POST /api/pedidos: sin bodega se deriva la del producto")
    void pedidoSinBodegaDerivaLaDelProducto() throws Exception {
        String json = "{\"metodoPago\":\"EFECTIVO\",\"metodoEnvio\":\"RETIRO\","
            + "\"usuarioFinal\":{\"id\":" + cliA.getId() + "},"
            + "\"items\":[{\"producto\":{\"id\":" + prodA.getId() + "},\"cantidad\":1}]}";
        var res = mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        Pedido p = pedidoRepository.findAll().get(0);
        assertThat(p.getBodega().getId()).isEqualTo(bodA.getId());
    }

    @Test
    @DisplayName("POST /api/pedidos: id, origen y campos internos de item del cliente se ignoran")
    void pedidoDescartaIdOrigenYItemsInternos() throws Exception {
        String json = "{\"id\":999,\"origen\":\"ONLINE\",\"metodoPago\":\"EFECTIVO\",\"metodoEnvio\":\"RETIRO\","
            + "\"usuarioFinal\":{\"id\":" + cliA.getId() + "},\"bodega\":{\"id\":" + bodA.getId() + "},"
            + "\"items\":[{\"id\":888,\"producto\":{\"id\":" + prodA.getId() + "},\"cantidad\":1,"
            + "\"precioUnitarioMomento\":1,\"costoUnitarioMomento\":1,\"subtotalItem\":1,\"utilidadItem\":999,"
            + "\"descuentoAplicado\":99,\"estado\":2}]}";
        var res = mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        Pedido p = pedidoRepository.findAll().get(0);
        assertThat(p.getId()).isNotEqualTo(999L);
        assertThat(p.getOrigen()).isEqualTo(OrigenPedido.MANUAL.codigo());
        assertThat(p.getTotalPedido()).isEqualTo(2000);
        PedidoItem item = pedidoItemRepository.findConProductoByPedidoId(p.getId()).get(0);
        assertThat(item.getId()).isNotEqualTo(888L);
        assertThat(item.getPrecioUnitarioMomento()).isEqualTo(2000);
        assertThat(item.getCostoUnitarioMomento()).isEqualTo(1000);
        assertThat(item.getSubtotalItem()).isEqualTo(2000);
        assertThat(item.getUtilidadItem()).isEqualTo(1000);
        assertThat(item.getDescuentoAplicado()).isZero();
        assertThat(item.getEstado()).isEqualTo(Constants.ESTADO_ACTIVO);
    }

    @Test
    @DisplayName("POST /api/pedidos: costo de envio excesivo -> 400")
    void pedidoConEnvioExcesivo() throws Exception {
        assertThat(crear(cliA.getId(), bodA.getId(), ",\"costoEnvio\":100000001")).isEqualTo(400);
        assertThat(pedidoRepository.count()).isZero();
    }

    @Test
    @DisplayName("POST /api/pedidos: cantidad cero o excesiva -> 400")
    void pedidoConCantidadFueraDeRango() throws Exception {
        String base = "{\"metodoPago\":\"EFECTIVO\",\"metodoEnvio\":\"RETIRO\","
            + "\"usuarioFinal\":{\"id\":" + cliA.getId() + "},\"bodega\":{\"id\":" + bodA.getId() + "},"
            + "\"items\":[{\"producto\":{\"id\":" + prodA.getId() + "},\"cantidad\":%d}]}";
        for (int cantidad : new int[] {0, 1_000_001}) {
            var res = mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
                .contentType(MediaType.APPLICATION_JSON).content(String.format(base, cantidad))).andReturn().getResponse();
            assertThat(res.getStatus()).as("cantidad " + cantidad).isEqualTo(400);
        }
        assertThat(pedidoRepository.count()).isZero();
    }

    @Test
    @DisplayName("POST /api/pedidos: envío negativo → 400")
    void pedidoConEnvioNegativo() throws Exception {
        assertThat(crear(cliA.getId(), bodA.getId(), ",\"costoEnvio\":-2000")).isEqualTo(400);
        assertThat(pedidoRepository.count()).isZero();
    }

    private String cuerpo(Long usuarioId, Long bodegaId, String extra) {
        return "{\"metodoPago\":\"EFECTIVO\",\"metodoEnvio\":\"RETIRO\",\"usuarioFinal\":{\"id\":" + usuarioId + "},"
            + "\"bodega\":{\"id\":" + bodegaId + "},\"items\":[{\"producto\":{\"id\":" + prodA.getId() + "},\"cantidad\":1}]" + extra + "}";
    }

    private int crear(Long usuarioId, Long bodegaId, String extra) throws Exception {
        return mockMvc.perform(post("/api/pedidos").header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo(usuarioId, bodegaId, extra))).andReturn().getResponse().getStatus();
    }

    private Empresa empresa(String nombre, String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setNombreComercial(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Bodega bodega(Empresa e) {
        return bodega(e, "Bodega " + e.getSlug());
    }

    private Bodega bodega(Empresa e, String nombre) {
        Bodega b = new Bodega();
        b.setNombreBodega(nombre);
        b.setDireccionExacta("San José");
        b.setTelefono("00000000");
        b.setAdminCliente(adminUser);
        b.setEmpresa(e);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b.setFechaCreacion(LocalDateTime.now());
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto producto(Empresa e, Bodega b) {
        Producto p = new Producto();
        p.setNombreProducto("Producto Entradas");
        p.setAdminCliente(adminUser);
        p.setEmpresa(e);
        p.setBodega(b);
        p.setCategoria(categoria);
        p.setPrecioCompra(1000);
        p.setPrecioVenta(2000);
        p.setStockActual(10);
        p.setEstado(Constants.ESTADO_ACTIVO);
        return productoRepository.saveAndFlush(p);
    }
}
