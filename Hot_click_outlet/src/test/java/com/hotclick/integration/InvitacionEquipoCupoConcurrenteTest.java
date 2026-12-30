package com.hotclick.integration;

import com.hotclick.exception.LimiteInvitacionesEquipoException;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.service.EquipoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Dos invitaciones a la vez, a correos distintos, por el último lugar: pasa una sola. Usa el servicio real (bloqueo del
 * negocio y conteo). El mismo caso con bloqueos de PostgreSQL está en {@link InvitacionEquipoConcurrentePostgresTest}.
 */
@DisplayName("Invitaciones de equipo en paralelo: no superan el cupo del plan ni el tope diario")
class InvitacionEquipoCupoConcurrenteTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlanRepository planRepository;
    @Autowired private InvitacionEquipoRepository invitaciones;
    @Autowired private EquipoService equipoService;

    private Plan plan;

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

    @Test
    @DisplayName("queda un lugar en el plan: una invitación entra y la otra recibe el límite del plan")
    void ultimoLugarDelPlan() throws Exception {
        Empresa negocio = negocioConDueno(2);

        assertThat(invitarALaVez(negocio.getId())).containsExactlyInAnyOrder("OK", PlanLimitException.class.getSimpleName());
        assertThat(pendientes(negocio)).isEqualTo(1);
    }

    @Test
    @DisplayName("queda un envío en el día: una invitación entra y la otra recibe el tope diario")
    void ultimoEnvioDelDia() throws Exception {
        Empresa negocio = negocioConDueno(-1);
        LocalDateTime antes = LocalDateTime.now(Constants.ZONA_CR).minusHours(1);
        jdbcTemplate.batchUpdate("""
            INSERT INTO hot_click_invitacion_equipo_tb
                (fk_id_empresa, correo, nombre, rol_en_empresa, token_hash, vence_en, revocado_en, fecha_creacion)
            VALUES (?, ?, 'Previa', 'EDITOR', ?, ?, ?, ?)
            """, java.util.stream.IntStream.range(0, 19).mapToObj(i -> new Object[] {
                negocio.getId(), "previa" + i + "@test.cr", "previa-" + i, antes.plusDays(7), antes, antes}).toList());

        assertThat(invitarALaVez(negocio.getId()))
            .containsExactlyInAnyOrder("OK", LimiteInvitacionesEquipoException.class.getSimpleName());
        assertThat(pendientes(negocio)).isEqualTo(1);
    }

    private int pendientes(Empresa negocio) {
        return invitaciones.listarPendientes(negocio.getId(), LocalDateTime.now(Constants.ZONA_CR)).size();
    }

    private List<String> invitarALaVez(Long empresaId) throws Exception {
        int hilos = 2;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            CountDownLatch listos = new CountDownLatch(hilos);
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<String>> resultados = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                String correo = "paralela" + i + "@test.cr";
                resultados.add(pool.submit(() -> {
                    listos.countDown();
                    salida.await(10, TimeUnit.SECONDS);
                    try {
                        equipoService.invitar(empresaId, "Persona Paralela", correo, "00000000", "EDITOR");
                        return "OK";
                    } catch (RuntimeException e) {
                        return e.getClass().getSimpleName();
                    }
                }));
            }
            assertThat(listos.await(10, TimeUnit.SECONDS)).isTrue();
            salida.countDown();
            List<String> r = new ArrayList<>();
            for (Future<String> f : resultados) r.add(f.get(30, TimeUnit.SECONDS));
            return r;
        } finally {
            pool.shutdownNow();
        }
    }

    private Empresa negocioConDueno(int maxUsuarios) {
        Plan p = new Plan();
        p.setNombre("CUPOPAR_" + System.nanoTime());
        p.setMaxUsuarios(maxUsuarios);
        plan = planRepository.saveAndFlush(p);
        Empresa e = new Empresa();
        e.setNombreEmpresa("cupo-paralelo");
        e.setSlug("cupo-paralelo");
        e.setCorreoEmpresa("cupo-paralelo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(plan);
        e = empresaRepository.saveAndFlush(e);
        Usuario dueno = crearUsuario("cupo-paralelo-dueno@test.cr", "Persona", obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        dueno.setEmpresa(e);
        dueno = usuarioRepository.saveAndFlush(dueno);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(dueno, e, "PROPIETARIO"));
        return e;
    }
}
