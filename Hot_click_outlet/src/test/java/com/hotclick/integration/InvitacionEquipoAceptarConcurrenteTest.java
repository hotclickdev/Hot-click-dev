package com.hotclick.integration;

import com.hotclick.exception.EnlaceNoVigenteException;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.service.EquipoService;
import com.hotclick.service.InvitacionEquipoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Aceptar invitaciones con el servicio real y varios hilos. El envío simultáneo está en
 * {@link InvitacionEquipoCupoConcurrenteTest} y el consumo del token en PostgreSQL en
 * {@link InvitacionEquipoConcurrentePostgresTest}.
 */
@DisplayName("Aceptar invitaciones de equipo en paralelo: un solo uso, cupo del plan y revocación")
class InvitacionEquipoAceptarConcurrenteTest extends BaseIntegrationTest {

    private static final String CONTRASENA = "Nueva12345";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlanRepository planRepository;
    @Autowired private InvitacionEquipoRepository invitaciones;
    @Autowired private EquipoService equipoService;
    @Autowired private InvitacionEquipoService invitacionService;

    private Plan plan;
    private Empresa negocio;

    @BeforeEach
    void datos() {
        Plan p = new Plan();
        p.setNombre("ACEPTAR_" + System.nanoTime());
        p.setMaxUsuarios(-1);
        plan = planRepository.saveAndFlush(p);
        Empresa e = new Empresa();
        e.setNombreEmpresa("aceptar-paralelo");
        e.setSlug("aceptar-paralelo");
        e.setCorreoEmpresa("aceptar-paralelo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(plan);
        negocio = empresaRepository.saveAndFlush(e);
        Usuario dueno = crearUsuario("aceptar-paralelo-dueno@test.cr", "Persona",
            obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        dueno.setEmpresa(negocio);
        dueno = usuarioRepository.saveAndFlush(dueno);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(dueno, negocio, "PROPIETARIO"));
    }

    @AfterEach
    void limpiar() {
        invitaciones.deleteAll();
        miembroEmpresaRepository.deleteAll();
        List<Usuario> usuarios = usuarioRepository.findAll();
        usuarios.forEach(u -> u.setEmpresa(null));
        usuarioRepository.saveAll(usuarios);
        empresaRepository.deleteAll();
        planRepository.deleteById(plan.getId());
    }

    private String invitar(String correo) {
        equipoService.invitar(negocio.getId(), "Persona Invitada", correo, "00000000", "EDITOR");
        return tokenInvitacionEnviadoA(correo);
    }

    private Callable<?> aceptar(String token) {
        return () -> {
            invitacionService.aceptarCuentaNueva(token, CONTRASENA);
            return "ACEPTADA";
        };
    }

    private int miembros() {
        return miembroEmpresaRepository.findByEmpresaIdAndEstado(negocio.getId(), 1).size();
    }

    @Test
    @DisplayName("el mismo enlace abierto varias veces a la vez crea una cuenta y una membresía")
    void mismoEnlace_unaSolaMembresia() throws Exception {
        String correo = "aceptar-uno@test.cr";
        String token = invitar(correo);

        List<Object> r = HilosEnParalelo.repetir(4, aceptar(token));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        assertThat(HilosEnParalelo.de(r, EnlaceNoVigenteException.class)).as("resultados %s", r).isEqualTo(3);
        assertThat(miembros()).as("dueño + una persona").isEqualTo(2);
        assertThat(usuarioRepository.findAll()).filteredOn(u -> correo.equals(u.getCorreo())).hasSize(1);
    }

    @Test
    @DisplayName("queda un lugar en el plan y se aceptan varias invitaciones distintas a la vez: entra una sola")
    void ultimoLugar_entraUnaSola() throws Exception {
        List<Callable<?>> aceptaciones = new ArrayList<>();
        for (int i = 0; i < 3; i++) aceptaciones.add(aceptar(invitar("aceptar-cupo" + i + "@test.cr")));
        plan.setMaxUsuarios(2);
        planRepository.saveAndFlush(plan);

        List<Object> r = HilosEnParalelo.correr(aceptaciones);

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        assertThat(HilosEnParalelo.de(r, PlanLimitException.class)).as("resultados %s", r).isEqualTo(2);
        assertThat(miembros()).isEqualTo(2);
    }

    @Test
    @DisplayName("aceptar mientras el dueño cancela: gana uno solo y hay membresía únicamente si ganó aceptar")
    void aceptarContraCancelar_ganaUnoSolo() throws Exception {
        for (int vuelta = 0; vuelta < 5; vuelta++) {
            int antes = miembros();
            String token = invitar("aceptar-cancelar" + vuelta + "@test.cr");
            Long id = invitaciones.findByTokenHash(InvitacionEquipoService.hashToken(token)).orElseThrow().getId();

            List<Object> r = HilosEnParalelo.correr(List.<Callable<?>>of(aceptar(token), () -> {
                equipoService.revocarInvitacion(id, negocio.getId());
                return "CANCELADA";
            }));

            assertThat(HilosEnParalelo.exitos(r)).as("vuelta %d, resultados %s", vuelta, r).isEqualTo(1);
            int esperados = "ACEPTADA".equals(r.get(0)) ? antes + 1 : antes;
            assertThat(miembros()).as("vuelta %d, resultados %s", vuelta, r).isEqualTo(esperados);
        }
    }
}
