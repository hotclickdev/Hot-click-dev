package com.hotclick.integration;

import com.hotclick.model.AuditoriaAdmin;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.AuditoriaAdminRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@DisplayName("Consola: el ADMIN de plataforma asigna el dueño y gestiona el equipo de un negocio")
class ConsolaPropietarioEquipoTest extends BaseIntegrationTest {

    private static final String DUENO = "PROPIETARIO";
    private static final String MOTIVO = "Venta del negocio";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private InvitacionEquipoRepository invitaciones;
    @MockitoSpyBean private AuditoriaAdminRepository auditorias;

    private Rol rolVendedor;
    private Empresa emp;
    private Usuario dueno;
    private Usuario editor;

    @BeforeEach
    void setUp() {
        rolVendedor = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        emp = new Empresa();
        emp.setNombreEmpresa("consola-dueno"); emp.setNombreComercial("consola-dueno"); emp.setSlug("consola-dueno");
        emp.setCorreoEmpresa("consola-dueno@test.cr"); emp.setEstadoEmpresa("ACTIVO"); emp.setFechaRegistro(LocalDateTime.now());
        emp = empresaRepository.saveAndFlush(emp);
        dueno = miembro("cd-dueno@test.cr", DUENO);
        editor = miembro("cd-editor@test.cr", "EDITOR");
    }

    @AfterEach
    void limpiar() {
        reset(auditorias);
        auditorias.deleteAll();
        invitaciones.deleteAll();
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Usuario miembro(String correo, String rolEquipo) {
        Usuario u = sinFila(correo);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, emp, rolEquipo));
        return u;
    }

    private Usuario sinFila(String correo) {
        Usuario u = crearUsuario(correo, "Persona", rolVendedor);
        u.setEmpresa(emp);
        return usuarioRepository.saveAndFlush(u);
    }

    private int enviar(MockHttpServletRequestBuilder pedido, String token, String json) throws Exception {
        return mockMvc.perform(pedido.header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(json))
            .andReturn().getResponse().getStatus();
    }

    private int asignar(String token, String json) throws Exception {
        return enviar(put("/api/admin/empresas/" + emp.getId() + "/propietario"), token, json);
    }

    private String porId(Usuario u) {
        return "{\"usuarioId\":" + u.getId() + ",\"motivo\":\"" + MOTIVO + "\"}";
    }

    private String porCorreo(String correo) {
        return "{\"nombre\":\"Persona Nueva\",\"correo\":\"" + correo + "\",\"motivo\":\"" + MOTIVO + "\"}";
    }

    private String rolDe(Usuario u) {
        return miembroEmpresaRepository.findByUsuarioIdAndEmpresaIdAndEstado(u.getId(), emp.getId(), 1)
            .map(MiembroEmpresa::getRolEnEmpresa).orElse(null);
    }

    private List<Long> duenos() {
        return miembroEmpresaRepository.findByEmpresaIdAndEstado(emp.getId(), 1).stream()
            .filter(m -> DUENO.equals(m.getRolEnEmpresa())).map(m -> m.getUsuario().getId()).toList();
    }

    private List<String> acciones() {
        return auditorias.findAll().stream().map(AuditoriaAdmin::getAccion).toList();
    }

    @Test
    @DisplayName("un miembro queda como único dueño, el anterior pasa a ADMIN y queda auditado con el motivo")
    void asignaMiembro() throws Exception {
        assertThat(asignar(adminToken, porId(editor))).isEqualTo(200);

        assertThat(duenos()).containsExactly(editor.getId());
        assertThat(rolDe(dueno)).isEqualTo("ADMIN");
        assertThat(auditorias.findAll()).anySatisfy(a -> {
            assertThat(a.getAccion()).isEqualTo("EMPRESA_PROPIETARIO");
            assertThat(a.getAdminId()).isEqualTo(adminUser.getId());
            assertThat(a.getEmpresaId()).isEqualTo(emp.getId());
            assertThat(a.getDetalle()).contains(MOTIVO);
        });
    }

    @Test
    @DisplayName("un dueño antiguo sin fila de equipo también pasa a ADMIN")
    void duenoAntiguoSinFila() throws Exception {
        Usuario antiguo = sinFila("cd-antiguo@test.cr");
        assertThat(asignar(adminToken, porId(editor))).isEqualTo(200);
        assertThat(rolDe(antiguo)).isEqualTo("ADMIN");
        assertThat(duenos()).containsExactly(editor.getId());
    }

    @Test
    @DisplayName("sin motivo no se cambia nada")
    void motivoObligatorio() throws Exception {
        assertThat(asignar(adminToken, "{\"usuarioId\":" + editor.getId() + "}")).isEqualTo(400);
        String ruta = "/api/admin/empresas/" + emp.getId() + "/equipo/" + editor.getId();
        assertThat(enviar(put(ruta + "/rol"), adminToken, "{\"rolEnEmpresa\":\"LECTOR\"}")).isEqualTo(400);
        assertThat(enviar(delete(ruta), adminToken, "{}")).isEqualTo(400);
        assertThat(duenos()).containsExactly(dueno.getId());
        assertThat(rolDe(editor)).isEqualTo("EDITOR");
    }

    @Test
    @DisplayName("si la auditoría falla, no cambia el dueño ni el equipo")
    void sinAuditoriaNoCambia() throws Exception {
        doThrow(new IllegalStateException("sin auditoría")).when(auditorias).save(any(AuditoriaAdmin.class));
        String ruta = "/api/admin/empresas/" + emp.getId() + "/equipo/" + editor.getId();

        assertThat(asignar(adminToken, porId(editor))).isGreaterThanOrEqualTo(400);
        assertThat(asignar(adminToken, porCorreo("cd-nueva@test.cr"))).isGreaterThanOrEqualTo(400);
        assertThat(enviar(put(ruta + "/rol"), adminToken, "{\"rolEnEmpresa\":\"LECTOR\",\"motivo\":\"" + MOTIVO + "\"}"))
            .isGreaterThanOrEqualTo(400);
        assertThat(enviar(delete(ruta), adminToken, "{\"motivo\":\"" + MOTIVO + "\"}")).isGreaterThanOrEqualTo(400);

        assertThat(duenos()).containsExactly(dueno.getId());
        assertThat(rolDe(editor)).isEqualTo("EDITOR");
        assertThat(invitaciones.count()).isZero();
    }

    @Test
    @DisplayName("solo el ADMIN de plataforma: ni el dueño ni un ADMIN de equipo pueden")
    void soloAdminDePlataforma() throws Exception {
        Usuario adminEquipo = miembro("cd-admin@test.cr", "ADMIN");
        assertThat(asignar(tokenPara(dueno, Constants.ROL_EMPRENDEDOR), porId(editor))).isEqualTo(403);
        assertThat(asignar(tokenPara(adminEquipo, Constants.ROL_EMPRENDEDOR), porId(adminEquipo))).isEqualTo(403);
        assertThat(duenos()).containsExactly(dueno.getId());
    }

    @Test
    @DisplayName("una cuenta de plataforma no puede ser dueña, ni por correo ni siendo miembro")
    void cuentaDePlataformaNo() throws Exception {
        assertThat(asignar(adminToken, porCorreo(adminUser.getCorreo()))).isEqualTo(400);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(adminUser, emp, "EDITOR"));
        assertThat(asignar(adminToken, porId(adminUser))).isEqualTo(400);
        assertThat(duenos()).containsExactly(dueno.getId());
        assertThat(invitaciones.count()).isZero();
    }

    @Test
    @DisplayName("alguien de afuera no se asigna por id; quien ya es dueño tampoco")
    void ajenoYRepetido() throws Exception {
        assertThat(asignar(adminToken, porId(testUser))).isEqualTo(404);
        assertThat(asignar(adminToken, porId(dueno))).isEqualTo(400);
        assertThat(duenos()).containsExactly(dueno.getId());
    }

    @Test
    @DisplayName("correo invitado: el dueño actual sigue hasta que la persona acepta")
    void correoInvitado() throws Exception {
        String correo = "cd-nueva@test.cr";
        assertThat(asignar(adminToken, porCorreo(correo))).isEqualTo(200);
        assertThat(duenos()).containsExactly(dueno.getId());

        assertThat(aceptar(tokenInvitacionEnviadoA(correo))).isEqualTo(200);
        assertThat(duenos()).containsExactly(usuarioRepository.findByCorreo(correo).orElseThrow().getId());
        assertThat(rolDe(dueno)).isEqualTo("ADMIN");
        assertThat(acciones()).contains("EMPRESA_PROPIETARIO_INVITADO", "EMPRESA_PROPIETARIO");
    }

    @Test
    @DisplayName("una invitación de dueño vieja deja de servir cuando se asigna a otra persona")
    void invitacionViejaRevocada() throws Exception {
        String correo = "cd-vieja@test.cr";
        assertThat(asignar(adminToken, porCorreo(correo))).isEqualTo(200);
        String token = tokenInvitacionEnviadoA(correo);
        assertThat(asignar(adminToken, porId(editor))).isEqualTo(200);

        assertThat(aceptar(token)).isEqualTo(410);
        assertThat(duenos()).containsExactly(editor.getId());
    }

    @Test
    @DisplayName("cambia el rol (también a CAJERO) y quita a un miembro, con auditoría; al dueño no se le toca")
    void rolYQuitar() throws Exception {
        String equipo = "/api/admin/empresas/" + emp.getId() + "/equipo/";
        String quitar = "{\"motivo\":\"" + MOTIVO + "\"}";
        for (String rol : List.of("ADMIN", "LECTOR", "CAJERO", "EDITOR")) {
            assertThat(enviar(put(equipo + editor.getId() + "/rol"), adminToken,
                "{\"rolEnEmpresa\":\"" + rol + "\",\"motivo\":\"" + MOTIVO + "\"}")).isEqualTo(200);
            assertThat(rolDe(editor)).isEqualTo(rol);
        }
        assertThat(enviar(put(equipo + editor.getId() + "/rol"), adminToken,
            "{\"rolEnEmpresa\":\"PROPIETARIO\",\"motivo\":\"" + MOTIVO + "\"}")).isEqualTo(400);
        assertThat(enviar(delete(equipo + dueno.getId()), adminToken, quitar)).isEqualTo(400);
        assertThat(enviar(delete(equipo + editor.getId()), adminToken, quitar)).isEqualTo(200);

        assertThat(rolDe(editor)).isNull();
        assertThat(duenos()).containsExactly(dueno.getId());
        assertThat(acciones()).contains("EQUIPO_CAMBIO_ROL", "EQUIPO_ELIMINAR");
    }

    private int aceptar(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/equipo-invitacion/aceptar-cuenta-nueva").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"contrasena\":\"Clave12345\"}"))
            .andReturn().getResponse().getStatus();
    }
}
