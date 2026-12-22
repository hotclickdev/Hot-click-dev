package com.hotclick.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * «Quitar» corta el acceso a esa tienda aunque la persona pertenezca a otro negocio: ni el token que ya tenía, ni el
 * refresh, ni un inicio de sesión nuevo la devuelven a la tienda de la que salió.
 */
@DisplayName("Equipo — quitar a un miembro corta el acceso aunque tenga otro negocio")
class EquipoQuitarCortaAccesoTest extends BaseIntegrationTest {

    private static final String CLAVE = "Test1234!";
    private static final String PEDIDOS = "/api/pedidos/pendientes";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ObjectMapper json;

    private Rol rol;
    private Empresa tiendaA;
    private Empresa tiendaB;
    private String duenoA;

    @BeforeEach
    void setUp() {
        rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        tiendaA = empresa("quitar-a");
        tiendaB = empresa("quitar-b");
        Usuario dueno = persona("quitar-dueno@test.cr", tiendaA);
        membresia(dueno, tiendaA, "PROPIETARIO", 1);
        duenoA = tokenPara(dueno, Constants.ROL_EMPRENDEDOR);
    }

    @AfterEach
    void limpiar() {
        miembroEmpresaRepository.deleteAll();
        List<Usuario> usuarios = usuarioRepository.findAll();
        usuarios.forEach(u -> u.setEmpresa(null));
        usuarioRepository.saveAll(usuarios);
        empresaRepository.deleteAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {"EDITOR", "ADMIN", "LECTOR", "CAJERO"})
    @DisplayName("con otro negocio: token anterior 401, refresh 401 y el login nuevo entra a la otra tienda")
    void conOtroNegocio(String rolEquipo) throws Exception {
        Usuario ana = persona("quitar-ana@test.cr", tiendaA);
        membresia(ana, tiendaA, rolEquipo, 1);
        String tokenA = "Bearer " + jwtUtil.generateToken(ana.getCorreo(), ana.getId(), Constants.ROL_EMPRENDEDOR,
            tiendaA.getId(), tiendaA.getSlug());
        Cookie refresh = login(ana).getCookie(RefreshTokenService.COOKIE_NAME);
        membresia(ana, tiendaB, "EDITOR", 1);
        assertThat(estado(tokenA)).isNotEqualTo(401);

        quitar(ana);

        assertThat(estado(tokenA)).isEqualTo(401);
        assertThat(mockMvc.perform(post("/api/auth/refresh").cookie(refresh).contentType(MediaType.APPLICATION_JSON)
            .content("{}")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(empresaDelToken(login(ana))).isEqualTo(tiendaB.getId());
        Usuario guardada = usuarioRepository.findById(ana.getId()).orElseThrow();
        assertThat(guardada.getEstado()).isEqualTo(Constants.ESTADO_ACTIVO);
        assertThat(guardada.getEmpresaId()).isEqualTo(tiendaB.getId());
    }

    @Test
    @DisplayName("sin otro negocio: el token anterior no sirve y no puede iniciar sesión")
    void sinOtroNegocio() throws Exception {
        Usuario ana = persona("quitar-ana@test.cr", tiendaA);
        membresia(ana, tiendaA, "EDITOR", 1);
        String token = tokenPara(ana, Constants.ROL_EMPRENDEDOR);

        quitar(ana);

        assertThat(estado(token)).isNotEqualTo(200);
        assertThat(login(ana).getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("cuentas ya quitadas antes de este arreglo: usuario.empresa sigue en A, pero no se entra a A")
    void datosAnteriores() throws Exception {
        Usuario ana = persona("quitar-ana@test.cr", tiendaA);
        membresia(ana, tiendaA, "CAJERO", 0);
        membresia(ana, tiendaB, "EDITOR", 1);

        assertThat(empresaDelToken(login(ana))).isEqualTo(tiendaB.getId());
        // Token sin negocio: tampoco cae a usuario.empresa.
        assertThat(estado(tokenPara(ana, Constants.ROL_EMPRENDEDOR))).isEqualTo(403);
    }

    @Test
    @DisplayName("control: el dueño antiguo sin fila de membresía sigue entrando a su negocio")
    void duenoAntiguoSinFila() throws Exception {
        Usuario antiguo = persona("quitar-antiguo@test.cr", tiendaB);

        assertThat(empresaDelToken(login(antiguo))).isEqualTo(tiendaB.getId());
        assertThat(estado(tokenPara(antiguo, Constants.ROL_EMPRENDEDOR))).isEqualTo(200);
    }

    private void quitar(Usuario u) throws Exception {
        assertThat(mockMvc.perform(delete("/api/empresa/equipo/" + u.getId()).header("Authorization", duenoA))
            .andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private int estado(String token) throws Exception {
        return mockMvc.perform(get(PEDIDOS).header("Authorization", token)).andReturn().getResponse().getStatus();
    }

    private MockHttpServletResponse login(Usuario u) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"correo\":\"" + u.getCorreo() + "\",\"contrasena\":\"" + CLAVE + "\"}")).andReturn().getResponse();
    }

    private Long empresaDelToken(MockHttpServletResponse respuesta) throws Exception {
        assertThat(respuesta.getStatus()).isEqualTo(200);
        JsonNode token = json.readTree(respuesta.getContentAsString()).findValue("accessToken");
        assertThat(token).as("el login debe devolver un access token").isNotNull();
        return jwtUtil.extractEmpresaId(token.asText());
    }

    private Usuario persona(String correo, Empresa principal) {
        Usuario u = crearUsuario(correo, "Persona", rol);
        u.setEmpresa(principal);
        return usuarioRepository.saveAndFlush(u);
    }

    private void membresia(Usuario u, Empresa e, String rolEquipo, int estado) {
        MiembroEmpresa m = new MiembroEmpresa(u, e, rolEquipo);
        m.setEstado(estado);
        miembroEmpresaRepository.saveAndFlush(m);
    }

    private Empresa empresa(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }
}
