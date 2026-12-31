package com.hotclick.integration;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Rol;
import com.hotclick.model.TurnoCaja;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.TurnoCajaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * CONC-11: la apertura de caja se protege solo con el bloqueo de la fila del negocio (no hay índice único en la base).
 * Si alguien quita ese bloqueo o cambia el orden, estas pruebas fallan.
 */
@DisplayName("[CONC-11] Turno de caja con varios hilos")
class TurnoCajaConcurrenteTest extends BaseIntegrationTest {

    private static final String ABIERTO = "ABIERTO";
    private static final int HILOS = 6;

    @MockitoBean private CompanyScope companyScope;
    @Autowired private TurnoCajaService turnoCajaService;
    @Autowired private TurnoCajaRepository turnos;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlanRepository planRepository;

    private Plan plan;
    private Empresa empresa;

    @BeforeEach
    void datos() {
        Plan p = new Plan();
        p.setNombre("CAJACONC_" + System.nanoTime());
        p.setMaxCajas(1);
        plan = planRepository.saveAndFlush(p);
        Empresa e = new Empresa();
        e.setNombreEmpresa("caja-paralela");
        e.setSlug("caja-paralela");
        e.setCorreoEmpresa("caja-paralela@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(plan);
        empresa = empresaRepository.saveAndFlush(e);
        when(companyScope.isAdminIT()).thenReturn(true);
    }

    @AfterEach
    void limpiar() {
        turnos.deleteAll();
        empresaRepository.deleteAll();
        planRepository.deleteById(plan.getId());
    }

    @Test
    @DisplayName("el mismo cajero abre varias veces a la vez: un solo turno, y todos reciben ese")
    void mismoCajero_unSoloTurno() throws Exception {
        List<Object> r = HilosEnParalelo.repetir(HILOS,
            () -> turnoCajaService.abrirTurno(adminUser.getId(), empresa.getId(), 1000).getId());

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(HILOS);
        assertThat(r).as("todos reciben el mismo turno").containsOnly(r.get(0));
        assertThat(turnos.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("cajeros distintos abren a la vez con un plan de 1 caja: abre uno y los demás reciben el límite")
    void cajerosDistintos_respetanElTopeDelPlan() throws Exception {
        Rol rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        List<Callable<?>> aperturas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) {
            Usuario cajero = crearUsuario("cajero" + i + "-paralelo@test.cr", "Cajero", rol);
            aperturas.add(() -> turnoCajaService.abrirTurno(cajero.getId(), empresa.getId(), 0).getId());
        }

        List<Object> r = HilosEnParalelo.correr(aperturas);

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        assertThat(HilosEnParalelo.de(r, PlanLimitException.class)).as("resultados %s", r).isEqualTo(HILOS - 1L);
        assertThat(turnos.countByEmpresa_IdAndEstado(empresa.getId(), ABIERTO)).isEqualTo(1);
    }

    @Test
    @DisplayName("ventas simultáneas en el mismo turno: no se pierde ninguna suma")
    void ventasSimultaneas_sumanTodas() throws Exception {
        Long turnoId = turnoCajaService.abrirTurno(adminUser.getId(), empresa.getId(), 0).getId();

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> {
            turnoCajaService.actualizarTotales(turnoId, "EFECTIVO", 1000);
            return "OK";
        });

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(HILOS);
        TurnoCaja t = turnos.findById(turnoId).orElseThrow();
        assertThat(t.getTotalEfectivo()).isEqualTo(HILOS * 1000);
        assertThat(t.getNumTransacciones()).isEqualTo(HILOS);
    }

    @Test
    @DisplayName("cierre repetido a la vez: cierra uno y el cuadre es el de ese cierre")
    void cierreSimultaneo_unoSolo() throws Exception {
        Long turnoId = turnoCajaService.abrirTurno(adminUser.getId(), empresa.getId(), 500).getId();
        turnoCajaService.actualizarTotales(turnoId, "EFECTIVO", 1000);

        List<Object> r = HilosEnParalelo.repetir(4, () -> turnoCajaService.cerrarTurno(turnoId, 1500, null).getId());

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        assertThat(HilosEnParalelo.de(r, IllegalStateException.class)).as("resultados %s", r).isEqualTo(3);
        TurnoCaja t = turnos.findById(turnoId).orElseThrow();
        assertThat(t.getEstado()).isEqualTo("CERRADO");
        assertThat(t.getDiferencia()).isZero();
    }

    @Test
    @DisplayName("sumas y cierre a la vez: el cuadre incluye exactamente las ventas que no se rechazaron")
    void sumasContraCierre_cuadranConLoAceptado() throws Exception {
        Long turnoId = turnoCajaService.abrirTurno(adminUser.getId(), empresa.getId(), 500).getId();
        List<Callable<?>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) {
            tareas.add(() -> turnoCajaService.actualizarTotales(turnoId, "EFECTIVO", 1000));
        }
        tareas.add(() -> turnoCajaService.cerrarTurno(turnoId, 500, null).getId());

        List<Object> r = HilosEnParalelo.correr(tareas);

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(HILOS + 1L);
        int aceptadas = (int) r.stream().filter(Boolean.FALSE::equals).count();
        TurnoCaja t = turnos.findById(turnoId).orElseThrow();
        assertThat(t.getTotalEfectivo()).isEqualTo(aceptadas * 1000);
        assertThat(t.getMontoCalculado()).isEqualTo(500 + aceptadas * 1000);
    }

    @Test
    @DisplayName("cierre entre la lectura y la suma: el turno CERRADO no recibe la venta tardía")
    void ventaTardia_sobreTurnoCerrado_noSuma() throws Exception {
        Long turnoId = turnoCajaService.abrirTurno(adminUser.getId(), empresa.getId(), 500).getId();

        // «Lectura»: el cajero ve su turno ABIERTO (igual que crearVenta con getTurnoActivo).
        assertThat(turnoCajaService.getTurnoActivo(adminUser.getId(), empresa.getId())).isPresent();

        // El cierre gana la carrera: queda CERRADO antes de la «suma» de la venta ya leída.
        turnoCajaService.cerrarTurno(turnoId, 500, null);

        // La venta tardía corre sobre el turno CERRADO: no muta totales ni transacciones.
        assertThat(turnoCajaService.actualizarTotales(turnoId, "EFECTIVO", 1000)).isTrue();

        TurnoCaja t = turnos.findById(turnoId).orElseThrow();
        assertThat(t.getEstado()).isEqualTo("CERRADO");
        assertThat(t.getTotalEfectivo()).isZero();
        assertThat(t.getNumTransacciones()).isZero();
        assertThat(t.getDiferencia()).isZero();
    }
}
