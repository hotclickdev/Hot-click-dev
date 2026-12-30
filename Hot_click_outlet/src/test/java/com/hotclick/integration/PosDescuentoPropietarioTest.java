package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.model.Rol;
import com.hotclick.model.TurnoCaja;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.TurnoCajaRepository;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regresión H-45: el PROPIETARIO del negocio no podía aplicar descuento en caja si su usuario no traía la autoridad
 * {@code pos.descuento} (el resto de la caja sí lo deja entrar por el rol EMPRENDEDOR). El JWT lleva rol EMPRENDEDOR
 * para todo miembro del equipo, así que el rol solo no sirve para distinguir al dueño: se usa la membresía.
 *
 * Aquí ninguno de los usuarios tiene {@code pos.descuento}. Debe poder el PROPIETARIO (y el dueño antiguo sin fila de
 * membresía); no deben poder ADMIN de equipo, EDITOR ni CAJERO sin el permiso, y el LECTOR sigue sin escribir.
 */
@DisplayName("[REGRESION H-45] POS: el propietario aplica descuento sin la autoridad pos.descuento; el resto del equipo no")
class PosDescuentoPropietarioTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private TurnoCajaRepository turnoCajaRepository;
    @Autowired private PropietarioGuard propietarioGuard;

    private Empresa empresa;
    private Bodega bodega;
    private Producto producto;
    private Usuario propietario, adminEquipo, editor, cajero, lector, duenoAntiguo;
    private String tPropietario, tAdminEquipo, tEditor, tCajero, tLector, tDuenoAntiguo;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresa = new Empresa();
        empresa.setNombreEmpresa("Pos Descuento");
        empresa.setSlug("pos-descuento-" + System.nanoTime());
        empresa.setCorreoEmpresa("pos-desc@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(empresa);

        propietario = miembro("pos-desc-prop@test.cr", "PROPIETARIO", rolEmp);
        adminEquipo = miembro("pos-desc-admin@test.cr", "ADMIN", rolEmp);
        editor      = miembro("pos-desc-editor@test.cr", "EDITOR", rolEmp);
        cajero      = miembro("pos-desc-cajero@test.cr", "CAJERO", rolEmp);
        lector      = miembro("pos-desc-lector@test.cr", "LECTOR", rolEmp);
        // Dueño antiguo: el negocio está en su usuario y no tiene fila en miembro_empresa.
        duenoAntiguo = crearUsuario("pos-desc-antiguo@test.cr", "Antiguo", rolEmp);
        duenoAntiguo.setEmpresa(empresa);
        duenoAntiguo = usuarioRepository.saveAndFlush(duenoAntiguo);

        for (Usuario u : new Usuario[] {propietario, adminEquipo, editor, cajero, lector, duenoAntiguo}) {
            TurnoCaja turno = new TurnoCaja();   // C-05: la caja exige un turno ABIERTO del usuario en este negocio
            turno.setUsuario(u);
            turno.setEmpresa(empresa);
            turnoCajaRepository.saveAndFlush(turno);
        }
        tPropietario = token(propietario);
        tAdminEquipo = token(adminEquipo);
        tEditor = token(editor);
        tCajero = token(cajero);
        tLector = token(lector);
        tDuenoAntiguo = token(duenoAntiguo);

        Categoria categoria = new Categoria();
        categoria.setNombreCategoria("Cat-PosDesc");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);
        bodega = new Bodega();
        bodega.setNombreBodega("Despacho PosDesc");
        bodega.setDireccionExacta("Calle 1");
        bodega.setTelefono("00000006");
        bodega.setHorarioApertura(LocalTime.of(8, 0));
        bodega.setHorarioCierre(LocalTime.of(18, 0));
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(bodega);

        producto = new Producto();
        producto.setNombreProducto("Pos Desc Prod");
        producto.setSku("SKU-POS-DESC-" + System.nanoTime());
        producto.setPrecioVenta(10000);
        producto.setPrecioCompra(7000);
        producto.setStockActual(20);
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
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Usuario miembro(String correo, String rolEquipo, Rol rol) {
        Usuario u = crearUsuario(correo, rolEquipo, rol);
        u.setEmpresa(empresa);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, empresa, rolEquipo));
        return u;
    }

    private String token(Usuario u) {
        return "Bearer " + jwtUtil.generateToken(
            u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug());
    }

    private String body(int descuento) {
        return String.format("{\"metodoPago\":\"EFECTIVO\",\"montoRecibido\":10000,\"descuentoGlobal\":%d,"
            + "\"bodegaId\":%d,\"clienteId\":null,\"items\":[{\"productoId\":%d,\"cantidad\":1}]}",
            descuento, bodega.getId(), producto.getId());
    }

    private void sinPedidos() {
        assertThat(pedidoRepository.findAll()).isEmpty();
        assertThat(productoRepository.findById(producto.getId()).orElseThrow().getStockActual()).isEqualTo(20);
    }

    @Test
    @DisplayName("PROPIETARIO sin pos.descuento: la venta con descuento pasa (200) y el pedido guarda el descuento")
    void propietarioAplicaDescuento() throws Exception {
        mockMvc.perform(post("/api/pos/venta").header("Authorization", tPropietario)
                .contentType(MediaType.APPLICATION_JSON).content(body(1000)))
            .andExpect(status().isOk());
        Pedido p = pedidoRepository.findAll().get(0);
        assertThat(p.getDescuentoTotal()).isEqualTo(1000);
        assertThat(p.getTotalPedido()).isEqualTo(9000);
    }

    @Test
    @DisplayName("Dueño antiguo (sin fila en miembro_empresa, negocio en su usuario): también aplica descuento")
    void duenoAntiguoAplicaDescuento() throws Exception {
        mockMvc.perform(post("/api/pos/venta").header("Authorization", tDuenoAntiguo)
                .contentType(MediaType.APPLICATION_JSON).content(body(500)))
            .andExpect(status().isOk());
        assertThat(pedidoRepository.findAll().get(0).getDescuentoTotal()).isEqualTo(500);
    }

    @Test
    @DisplayName("cotizar: el PROPIETARIO ve el total ya con el descuento")
    void propietarioCotizaConDescuento() throws Exception {
        mockMvc.perform(post("/api/pos/venta/cotizar").header("Authorization", tPropietario)
                .contentType(MediaType.APPLICATION_JSON).content(body(1000)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.descuento").value(1000));
    }

    @Test
    @DisplayName("ADMIN de equipo, EDITOR y CAJERO sin pos.descuento → 403 y no se vende nada")
    void restoDelEquipoSigueNecesitandoElPermiso() throws Exception {
        for (String t : new String[] {tAdminEquipo, tEditor, tCajero}) {
            mockMvc.perform(post("/api/pos/venta").header("Authorization", t)
                    .contentType(MediaType.APPLICATION_JSON).content(body(1000)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("Sin permiso para aplicar descuento")));
            mockMvc.perform(post("/api/pos/venta/cotizar").header("Authorization", t)
                    .contentType(MediaType.APPLICATION_JSON).content(body(1000)))
                .andExpect(status().isForbidden());
        }
        sinPedidos();
    }

    @Test
    @DisplayName("LECTOR sigue sin poder escribir en caja (403 del interceptor de solo lectura)")
    void lectorSigueBloqueado() throws Exception {
        mockMvc.perform(post("/api/pos/venta").header("Authorization", tLector)
                .contentType(MediaType.APPLICATION_JSON).content(body(1000)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(containsString("Lector")));
        sinPedidos();
    }

    @Test
    @DisplayName("miembro expulsado (fila inactiva, fk_id_empresa aún puesto): no es propietario y su token anterior da 401")
    void expulsadoNoSeCuelaComoDuenoAntiguo() throws Exception {
        // Igual que EquipoService.eliminar: la fila queda con estado 0 y el usuario conserva fk_id_empresa.
        // Se deja la cuenta ACTIVA (peor caso: miembro de otro negocio, no se marca SALIDA_EQUIPO).
        MiembroEmpresa fila = miembroEmpresaRepository
            .findByUsuarioIdAndEmpresaId(editor.getId(), empresa.getId()).orElseThrow();
        fila.setEstado(0);
        miembroEmpresaRepository.saveAndFlush(fila);
        assertThat(usuarioRepository.findById(editor.getId()).orElseThrow().getEmpresaId())
            .isEqualTo(empresa.getId());

        assertThat(propietarioGuard.esPropietario(
            usuarioRepository.findById(editor.getId()).orElseThrow(), empresa.getId())).isFalse();
        mockMvc.perform(post("/api/pos/venta").header("Authorization", tEditor)
                .contentType(MediaType.APPLICATION_JSON).content(body(1000)))
            .andExpect(status().isUnauthorized()); // el token de un negocio del que salió ya no autentica
        sinPedidos();
    }

    @Test
    @DisplayName("sin descuento nadie cambia: EDITOR y CAJERO venden normal (200)")
    void ventaSinDescuentoNoCambia() throws Exception {
        for (String t : new String[] {tEditor, tCajero}) {
            mockMvc.perform(post("/api/pos/venta").header("Authorization", t)
                    .contentType(MediaType.APPLICATION_JSON).content(body(0)))
                .andExpect(status().isOk());
        }
    }
}
