package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.InvitacionEquipo;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Reenviar y cancelar una invitación pendiente: solo el Dueño y solo las de su negocio. */
@DisplayName("Invitación de equipo — reenviar y revocar")
class InvitacionEquipoGestionTest extends BaseIntegrationTest {

    private static final String CORREO = "inv-gestion@test.cr";
    private static final String BASE = "/api/empresa/equipo/invitaciones/";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private InvitacionEquipoRepository invitaciones;

    private Empresa negocio;
    private Rol rol;
    private String dueno;
    private String duenoAjeno;

    @BeforeEach
    void setUp() throws Exception {
        rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        negocio = empresa("inv-gestion-a");
        dueno = miembro("inv-gestion-dueno@test.cr", "PROPIETARIO", negocio);
        duenoAjeno = miembro("inv-gestion-ajeno@test.cr", "PROPIETARIO", empresa("inv-gestion-b"));
        int st = estado(post("/api/empresa/equipo").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nombre\":\"Invitada Prueba\",\"correo\":\"" + CORREO + "\",\"rolEnEmpresa\":\"CAJERO\"}"), dueno);
        assertThat(st).isEqualTo(200);
    }

    @AfterEach
    void limpiar() {
        invitaciones.deleteAll();
        miembroEmpresaRepository.deleteAll();
        List<Usuario> usuarios = usuarioRepository.findAll();
        usuarios.forEach(u -> u.setEmpresa(null));
        usuarioRepository.saveAll(usuarios);
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("reenviar: el enlace nuevo sirve, el anterior no, y se conserva el rol")
    void reenviarRotaElToken() throws Exception {
        String viejo = tokenInvitacionEnviadoA(CORREO);
        assertThat(estado(post(BASE + pendiente().getId() + "/reenviar"), dueno)).isEqualTo(200);
        String nuevo = tokenInvitacionEnviadoA(CORREO);

        assertThat(nuevo).isNotEqualTo(viejo);
        assertThat(pendiente().getRolEnEmpresa()).isEqualTo("CAJERO");
        assertThat(aceptar(viejo)).isEqualTo(410);
        assertThat(aceptar(nuevo)).isEqualTo(200);
    }

    @Test
    @DisplayName("revocar: el enlace deja de servir, sale de pendientes y repetir da 404")
    void revocarInvalidaElEnlace() throws Exception {
        String token = tokenInvitacionEnviadoA(CORREO);
        Long id = pendiente().getId();
        assertThat(estado(delete(BASE + id), dueno)).isEqualTo(200);

        assertThat(pendientes()).isEmpty();
        assertThat(aceptar(token)).isEqualTo(410);
        assertThat(estado(delete(BASE + id), dueno)).isEqualTo(404);
        assertThat(estado(post(BASE + id + "/reenviar"), dueno)).isEqualTo(404);
    }

    @Test
    @DisplayName("IDOR: el dueño de otro negocio recibe 404 y la invitación sigue viva")
    void otroNegocioNoPuede() throws Exception {
        Long id = pendiente().getId();
        assertThat(estado(delete(BASE + id), duenoAjeno)).isEqualTo(404);
        assertThat(estado(post(BASE + id + "/reenviar"), duenoAjeno)).isEqualTo(404);
        assertThat(pendiente().getId()).isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EDITOR", "ADMIN", "LECTOR", "CAJERO"})
    @DisplayName("un miembro que no es el Dueño recibe 403 y la invitación sigue viva")
    void empleadoNoPuede(String rolEquipo) throws Exception {
        String empleado = miembro("inv-gestion-empleado@test.cr", rolEquipo, negocio);
        Long id = pendiente().getId();
        assertThat(estado(delete(BASE + id), empleado)).isEqualTo(403);
        assertThat(estado(post(BASE + id + "/reenviar"), empleado)).isEqualTo(403);
        assertThat(pendiente().getId()).isEqualTo(id);
    }

    @Test
    @DisplayName("sin sesión: 401")
    void sinSesion() throws Exception {
        Long id = pendiente().getId();
        assertThat(mockMvc.perform(delete(BASE + id)).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(post(BASE + id + "/reenviar")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    private int estado(MockHttpServletRequestBuilder req, String token) throws Exception {
        return mockMvc.perform(req.header("Authorization", token)).andReturn().getResponse().getStatus();
    }

    private int aceptar(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/equipo-invitacion/aceptar-cuenta-nueva")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"contrasena\":\"Clave12345\"}"))
            .andReturn().getResponse().getStatus();
    }

    private List<InvitacionEquipo> pendientes() {
        return invitaciones.listarPendientes(negocio.getId(), LocalDateTime.now(Constants.ZONA_CR));
    }

    private InvitacionEquipo pendiente() {
        List<InvitacionEquipo> vivas = pendientes();
        assertThat(vivas).hasSize(1);
        return vivas.get(0);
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

    private String miembro(String correo, String rolEquipo, Empresa e) {
        Usuario u = crearUsuario(correo, "Persona", rol);
        u.setEmpresa(e);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, e, rolEquipo));
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR);
    }
}
