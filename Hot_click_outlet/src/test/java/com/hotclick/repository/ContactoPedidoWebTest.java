package com.hotclick.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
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

/** Un pedido web escrito sin sesión solo muestra al negocio lo escrito en el pedido. */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:contacto_pedido_web;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("Contacto en pedidos web sin sesión")
class ContactoPedidoWebTest {

    @Autowired UsuarioRepository usuarios;
    @Autowired PedidoRepository pedidos;
    @Autowired EmpresaRepository empresas;
    @Autowired BodegaRepository bodegas;
    @Autowired RolRepository roles;

    @Test
    void cuentaExistenteNoPasaASerClienteYElInvitadoSi() {
        Usuario cuenta = usuario("REG-1", "cuenta@example.test");
        Usuario invitado = usuario("GUEST-1", "invitado@example.test");
        Empresa negocio = negocio(cuenta);
        pedido(negocio, cuenta, "Nombre escrito", "ONLINE");
        pedido(negocio, invitado, "Invitado escrito", "ONLINE");

        assertThat(usuarios.esClienteDeEmpresa(cuenta.getId(), negocio.getId())).isFalse();
        assertThat(pedidos.existsByUsuarioFinalIdAndEmpresaId(cuenta.getId(), negocio.getId())).isFalse();
        assertThat(usuarios.esClienteDeEmpresa(invitado.getId(), negocio.getId())).isTrue();

        pedido(negocio, cuenta, null, "ONLINE"); // compra con sesión
        assertThat(usuarios.esClienteDeEmpresa(cuenta.getId(), negocio.getId())).isTrue();
        assertThat(pedidos.existsByUsuarioFinalIdAndEmpresaId(cuenta.getId(), negocio.getId())).isTrue();
    }

    @Test
    void invitadoConLoginSocialNoCuentaYElTelefonoDeInvitadoNoSirveParaBuscar() {
        Usuario social = usuario("GUEST-3", "social@example.test");
        social.setClerkUserId("user_prueba");
        usuarios.saveAndFlush(social);
        Usuario invitado = usuario("GUEST-4", "compartida@example.test");
        com.hotclick.model.Rol rol = new com.hotclick.model.Rol();
        rol.setNombreRol("USUARIO_FINAL");
        invitado.setRoles(new java.util.ArrayList<>(java.util.List.of(roles.saveAndFlush(rol))));
        usuarios.saveAndFlush(invitado);
        Empresa negocio = negocio(social);
        pedido(negocio, social, "Nombre escrito", "ONLINE");
        pedido(negocio, invitado, "Invitado escrito", "ONLINE");

        assertThat(usuarios.esClienteDeEmpresa(social.getId(), negocio.getId())).isFalse();
        assertThat(usuarios.buscarClientesByEmpresa("compartida", negocio.getId())).hasSize(1);
        assertThat(usuarios.buscarClientesByEmpresa("61111", negocio.getId())).isEmpty();
    }

    @Test
    void elJsonNoTraeLosDatosDeLaCuenta() throws Exception {
        Usuario cuenta = usuario("REG-2", "otra@example.test");
        Pedido p = new Pedido();
        p.setUsuarioFinal(cuenta);
        p.setClienteNombre("Nombre escrito");
        p.setClienteTel("70000000");

        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(p);

        assertThat(json).contains("Nombre escrito", "70000000").doesNotContain("ApellidoCuenta", "61111111", "62222222");
    }

    @Test
    void pedidoManualDeOtroNegocioNoTraeElTelefonoDeLaCuentaDeInvitado() throws Exception {
        Usuario invitado = usuario("GUEST-5", "varios@example.test");
        Pedido manual = new Pedido();
        manual.setUsuarioFinal(invitado);
        manual.setOrigen("MANUAL");

        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(manual);

        assertThat(json).doesNotContain("61111111", "62222222");

        Pedido sinContacto = new Pedido(); // web sin nombre ni teléfono: por defecto tampoco sale lo de la cuenta
        sinContacto.setUsuarioFinal(usuario("REG-9", "nueve@example.test"));
        assertThat(new ObjectMapper().findAndRegisterModules().writeValueAsString(sinContacto))
            .doesNotContain("61111111", "62222222", "ApellidoCuenta");
    }

    private Usuario usuario(String identificacion, String correo) {
        Usuario u = new Usuario();
        u.setIdentificacion(identificacion);
        u.setNombre("Cuenta");
        u.setApellidoPaterno("ApellidoCuenta");
        u.setCorreo(correo);
        u.setTelefono("61111111");
        u.setTelefonoAlterno("62222222");
        u.setContrasenaHash("hash");
        return usuarios.saveAndFlush(u);
    }

    private Empresa negocio(Usuario dueno) {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Negocio prueba");
        e.setCorreoEmpresa("negocio@example.test");
        e.setSlug("negocio-prueba");
        return empresas.saveAndFlush(e);
    }

    private void pedido(Empresa negocio, Usuario u, String nombreEscrito, String origen) {
        com.hotclick.model.Bodega b = new com.hotclick.model.Bodega();
        b.setNombreBodega("Bodega");
        b.setDireccionExacta("San José");
        b.setTelefono("8888-0000");
        b.setAdminCliente(u);
        Pedido p = new Pedido();
        p.setNumeroPedido("PED-" + System.nanoTime());
        p.setSubtotal(1000);
        p.setTotalPedido(1000);
        p.setCostoTotalProductos(500);
        p.setUtilidadBruta(500);
        p.setMetodoPago("ONVO");
        p.setMetodoEnvio("CORREO");
        p.setEmpresa(negocio);
        p.setUsuarioFinal(u);
        p.setBodega(bodegas.saveAndFlush(b));
        p.setClienteNombre(nombreEscrito);
        p.setOrigen(origen);
        pedidos.saveAndFlush(p);
    }
}
