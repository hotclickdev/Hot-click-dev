package com.hotclick.service.suscripcion;

import com.hotclick.controller.EmprendePublicController;
import com.hotclick.dto.CupoEmprendedorEstado;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.SuscripcionRepository;
import com.hotclick.service.CupoEmprendedorService;
import com.hotclick.service.CupoEmprendedorService.ResultadoReserva;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Meses gratis por plan (decisión del dueño, 29-nov-2026): Emprendedor 2 meses para los primeros 70 negocios y 1 mes
 * del 71 en adelante; PYME y NEGOCIO_PLUS 1 mes. Todo configurable. El conteo de los 70 es el contador atómico del cupo
 * (UPDATE condicional) contra una BD real (H2 en modo PostgreSQL).
 */
@DisplayName("Meses gratis por plan: Emprendedor 2 meses (primeros 70) / 1 mes, PYME y Plus 1 mes")
class MesesGratisPorPlanTest {

    static final LocalDate HOY = LocalDate.now(Constants.ZONA_CR);

    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private final TrialPlanesPagoConfig mesesCfg = new TrialPlanesPagoConfig(30, "PYME,NEGOCIO_PLUS,EMPRENDEDOR");
    private final TrialPlanesPagoService politica =
        new TrialPlanesPagoService(mesesCfg, mock(EmpresaRepository.class), mock(SuscripcionRepository.class));

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
            "jdbc:h2:mem:meses_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=20000", "sa", "");
        jdbc = new JdbcTemplate(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        jdbc.execute("CREATE TABLE hot_click_cupo_emprendedor_tb (id SMALLINT PRIMARY KEY, "
            + "limite INTEGER NOT NULL DEFAULT 70, usados INTEGER NOT NULL DEFAULT 0)");
        jdbc.update("INSERT INTO hot_click_cupo_emprendedor_tb (id, limite, usados) VALUES (1, 70, 0)");
        jdbc.execute("CREATE TABLE hot_click_empresa_tb (id_empresa BIGINT PRIMARY KEY, "
            + "estado_plan VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE_CUPO', visibilidad_publica BOOLEAN NOT NULL DEFAULT FALSE, "
            + "trial_hasta DATE, fecha_venc_plan DATE, trial_emprendedor_hasta DATE, "
            + "trial_emprendedor_pos INTEGER, trial_emprendedor_titular_usuario BIGINT, "
            + "trial_emprendedor_titular_correo VARCHAR(160), primer_mes_gratis_usado_en TIMESTAMP)");
        jdbc.execute("CREATE UNIQUE INDEX uq_pos ON hot_click_empresa_tb (trial_emprendedor_pos)");
        jdbc.execute("CREATE UNIQUE INDEX uq_titular_usuario ON hot_click_empresa_tb (trial_emprendedor_titular_usuario)");
        jdbc.execute("CREATE UNIQUE INDEX uq_titular_correo ON hot_click_empresa_tb (trial_emprendedor_titular_correo)");
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("DROP ALL OBJECTS");
    }

    private CupoEmprendedorService cupo(int limite) {
        return new CupoEmprendedorService(jdbc, mock(PlanRepository.class), new TrialEmprendedorConfig(limite, 60),
            mock(SuscripcionRepository.class), null, false);
    }

    private Empresa negocio(long id) {
        jdbc.update("INSERT INTO hot_click_empresa_tb (id_empresa) VALUES (?)", id);
        Empresa e = new Empresa();
        e.setId(id);
        e.setPlanSaas("EMPRENDEDOR");
        e.setEstadoPlan("ACTIVO");
        e.setEstadoEmpresa("ACTIVO");
        return e;
    }

    private ResultadoReserva reservar(CupoEmprendedorService s, Empresa e, long persona) {
        return tx.execute(st -> s.reservarPuesto(e, persona, "p" + persona + "@example.com"));
    }

    /** Días gratis que recibe el negocio: con puesto, el trial del cupo; sin puesto, el mes normal de su plan. */
    private int diasQueRecibe(CupoEmprendedorService s, Empresa e, ResultadoReserva r) {
        if (r == ResultadoReserva.ASIGNADO) {
            s.aplicarTrial(e);
            return (int) ChronoUnit.DAYS.between(HOY, e.getTrialEmprendedorHasta());
        }
        return politica.diasTrial(e, "EMPRENDEDOR", HOY);
    }

    // ---------------------------------------------------------------- Emprendedor: primeros 70 vs 71

    @Test
    @DisplayName("Los primeros 70 reciben 2 meses (60 dias); el 71 recibe 1 mes (30 dias)")
    void primeros70DosMesesEl71UnMes() {
        CupoEmprendedorService s = cupo(70);
        for (int i = 1; i <= 70; i++) {
            Empresa e = negocio(i);
            ResultadoReserva r = reservar(s, e, i);
            assertThat(r).as("negocio " + i).isEqualTo(ResultadoReserva.ASIGNADO);
            assertThat(diasQueRecibe(s, e, r)).as("dias del negocio " + i).isEqualTo(60);
        }
        Empresa e71 = negocio(71);
        ResultadoReserva r71 = reservar(s, e71, 71);
        assertThat(r71).isEqualTo(ResultadoReserva.SIN_CUPO);
        assertThat(diasQueRecibe(s, e71, r71)).isEqualTo(30);
    }

    @Test
    @DisplayName("Concurrencia en el limite: con 1 puesto libre, dos altas simultaneas dan UN solo beneficiario de 2 meses")
    void dosHilosEnElLimite() throws Exception {
        CupoEmprendedorService s = cupo(70);
        for (int i = 1; i <= 69; i++) reservar(s, negocio(i), i);
        Empresa a = negocio(100);
        Empresa b = negocio(101);

        List<Callable<ResultadoReserva>> tareas = List.of(() -> reservar(s, a, 100), () -> reservar(s, b, 101));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<ResultadoReserva>> futuros = new ArrayList<>();
        for (Callable<ResultadoReserva> t : tareas) {
            futuros.add(pool.submit(() -> {
                salida.await();
                return t.call();
            }));
        }
        salida.countDown();
        ResultadoReserva ra = futuros.get(0).get(60, TimeUnit.SECONDS);
        ResultadoReserva rb = futuros.get(1).get(60, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(List.of(ra, rb)).containsExactlyInAnyOrder(ResultadoReserva.ASIGNADO, ResultadoReserva.SIN_CUPO);
        assertThat(jdbc.queryForObject("SELECT usados FROM hot_click_cupo_emprendedor_tb", Integer.class)).isEqualTo(70);
        Empresa ganador = ra == ResultadoReserva.ASIGNADO ? a : b;
        Empresa perdedor = ra == ResultadoReserva.ASIGNADO ? b : a;
        assertThat(diasQueRecibe(s, ganador, ResultadoReserva.ASIGNADO)).isEqualTo(60);
        assertThat(diasQueRecibe(s, perdedor, ResultadoReserva.SIN_CUPO)).isEqualTo(30);
    }

    @Test
    @DisplayName("Quien tuvo puesto del cupo no recibe ademas el mes de Emprendedor (ya tuvo sus 2 meses)")
    void conPuestoNoRecibeElMesExtra() {
        Empresa e = negocio(1);
        e.setTrialEmprendedorPos(5);
        assertThat(politica.elegible(e, "EMPRENDEDOR")).isFalse();
        e.setTrialEmprendedorPos(null);
        e.setEstadoPlan(Constants.ESTADO_PLAN_PENDIENTE_CUPO);
        assertThat(politica.elegible(e, "EMPRENDEDOR")).isFalse();
        e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        assertThat(politica.elegible(e, "EMPRENDEDOR")).isTrue();
    }

    @Test
    @DisplayName("Sec O5: liberar el puesto (rechazo / puesto heredado) marca el mes como usado: no recibe luego el mes de Emprendedor")
    void puestoLiberadoNoRecibeElMes() {
        CupoEmprendedorService s = cupo(70);
        Empresa e = negocio(1);
        assertThat(reservar(s, e, 1)).isEqualTo(ResultadoReserva.ASIGNADO);
        s.aplicarTrial(e);
        assertThat(politica.elegible(e, "EMPRENDEDOR")).isFalse();

        assertThat(Boolean.TRUE.equals(tx.execute(st -> s.liberarPuesto(e)))).isTrue();

        assertThat(e.getTrialEmprendedorPos()).isNull();
        assertThat(e.getPrimerMesGratisUsadoEn()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT primer_mes_gratis_usado_en FROM hot_click_empresa_tb WHERE id_empresa = 1",
            java.sql.Timestamp.class)).isNotNull();
        e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        assertThat(politica.elegible(e, "EMPRENDEDOR")).isFalse();
        assertThat(politica.diasTrial(e, "EMPRENDEDOR", HOY)).isZero();
    }

    @Test
    @DisplayName("Sec O2: una suscripcion Emprendedor ya activada (cualquier proveedor, incl. Stripe legado) cuenta como mes usado")
    void emprendedorActivadoConCualquierProveedorNoRecibe() {
        EmpresaRepository er = mock(EmpresaRepository.class);
        SuscripcionRepository sr = mock(SuscripcionRepository.class);
        TrialPlanesPagoService p = new TrialPlanesPagoService(mesesCfg, er, sr);
        Empresa e = negocio(7);
        e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        assertThat(p.elegible(e, "EMPRENDEDOR")).isTrue();
        when(sr.tuvoEmprendedorActivado(7L)).thenReturn(true);
        assertThat(p.elegible(e, "EMPRENDEDOR")).isFalse();
        // No afecta a PYME: ese historial lo decide tuvoPlanDePago.
        assertThat(p.elegible(e, "PYME")).isTrue();
    }

    // ---------------------------------------------------------------- PYME y Negocio Plus

    @Test
    @DisplayName("PYME y NEGOCIO_PLUS: 1 mes (30 dias), una vez por negocio")
    void pymeYPlusUnMes() {
        Empresa e = negocio(1);
        assertThat(politica.diasTrial(e, "PYME", HOY)).isEqualTo(30);
        assertThat(politica.diasTrial(e, "NEGOCIO_PLUS", HOY)).isEqualTo(30);
        e.setPrimerMesGratisUsadoEn(LocalDateTime.now());
        assertThat(politica.diasTrial(e, "PYME", HOY)).isZero();
        assertThat(politica.diasTrial(e, "EMPRENDEDOR", HOY)).isZero();
    }

    // ---------------------------------------------------------------- liberarMarca

    @Test
    @DisplayName("liberarMarca NO devuelve cupo: el contador no cambia y el negocio liberado solo vuelve a 1 mes, nunca a 2")
    void liberarMarcaNoDevuelveCupo() {
        CupoEmprendedorService s = cupo(70);
        for (int i = 1; i <= 70; i++) reservar(s, negocio(i), i);
        int antes = jdbc.queryForObject("SELECT usados FROM hot_click_cupo_emprendedor_tb", Integer.class);

        EmpresaRepository empresaRepo = mock(EmpresaRepository.class);
        TrialPlanesPagoService conRepo = new TrialPlanesPagoService(mesesCfg, empresaRepo, mock(SuscripcionRepository.class));
        var scope = mock(com.hotclick.security.CompanyScope.class);
        when(scope.isAdminIT()).thenReturn(true);
        ReflectionTestUtils.setField(conRepo, "companyScope", scope);
        Empresa liberada = negocio(200);
        liberada.setPrimerMesGratisUsadoEn(LocalDateTime.now());
        when(empresaRepo.findById(200L)).thenReturn(Optional.of(liberada));
        when(empresaRepo.limpiarPrimerMesGratis(200L)).thenReturn(1);

        assertThat(conRepo.liberarMarca(200L, "Abandono antes de la tarjeta")).isTrue();
        liberada.setPrimerMesGratisUsadoEn(null);

        assertThat(jdbc.queryForObject("SELECT usados FROM hot_click_cupo_emprendedor_tb", Integer.class)).isEqualTo(antes);
        assertThat(conRepo.diasTrial(liberada, "EMPRENDEDOR", HOY)).isEqualTo(30);
        assertThat(reservar(s, liberada, 200)).isEqualTo(ResultadoReserva.SIN_CUPO);
    }

    @Test
    @DisplayName("liberarMarca: solo ADMIN de plataforma, sin impersonar")
    void liberarMarcaAutorizacion() {
        TrialPlanesPagoService conRepo = new TrialPlanesPagoService(mesesCfg, mock(EmpresaRepository.class),
            mock(SuscripcionRepository.class));
        var comprador = mock(com.hotclick.security.CompanyScope.class);
        var impersonando = mock(com.hotclick.security.CompanyScope.class);
        when(impersonando.isAdminIT()).thenReturn(true);
        when(impersonando.isImpersonating()).thenReturn(true);
        for (var scope : new com.hotclick.security.CompanyScope[] {null, comprador, impersonando}) {
            ReflectionTestUtils.setField(conRepo, "companyScope", scope);
            assertThatThrownBy(() -> conRepo.liberarMarca(1L, "motivo"))
                .isInstanceOf(com.hotclick.exception.TenantAccessDeniedException.class);
        }
    }

    // ---------------------------------------------------------------- configuracion y oferta (servidor)

    @Test
    @DisplayName("Config: meses por plan y dias por mes configurables; valores invalidos abortan el arranque")
    void configMesesPorPlan() {
        TrialPlanesPagoConfig c = new TrialPlanesPagoConfig(30, "PYME,NEGOCIO_PLUS,EMPRENDEDOR",
            "PYME=1,NEGOCIO_PLUS=2,EMPRENDEDOR=0");
        assertThat(c.diasOferta("PYME")).isEqualTo(30);
        assertThat(c.diasOferta("NEGOCIO_PLUS")).isEqualTo(60);
        assertThat(c.diasOferta("EMPRENDEDOR")).isZero();
        assertThat(new TrialPlanesPagoConfig(30, "PYME,NEGOCIO_PLUS,EMPRENDEDOR", "").diasOferta("EMPRENDEDOR")).isEqualTo(30);
        assertThat(new TrialPlanesPagoConfig(0, "PYME", "PYME=3").diasOferta("PYME")).isZero();
        assertThatThrownBy(() -> new TrialPlanesPagoConfig(30, "PYME", "PYME=13")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TrialPlanesPagoConfig(30, "PYME", "PYME=-1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TrialPlanesPagoConfig(30, "PYME", "PYME=x")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TrialPlanesPagoConfig(30, "PYME", "GRATIS=1")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("OfertaMesesGratis (servidor): Emprendedor 60 dias con cupo y 30 sin cupo; PYME/Plus 30")
    void ofertaCalculadaEnServidor() {
        CupoEmprendedorService conCupo = mock(CupoEmprendedorService.class);
        when(conCupo.estadoPublico()).thenReturn(CupoEmprendedorEstado.of(10, 70));
        CupoEmprendedorService sinCupo = mock(CupoEmprendedorService.class);
        when(sinCupo.estadoPublico()).thenReturn(CupoEmprendedorEstado.of(70, 70));
        TrialEmprendedorConfig emp = new TrialEmprendedorConfig(70, 60);

        OfertaMesesGratis a = new OfertaMesesGratis(mesesCfg, emp, conCupo);
        OfertaMesesGratis b = new OfertaMesesGratis(mesesCfg, emp, sinCupo);
        assertThat(a.diasOferta("EMPRENDEDOR")).isEqualTo(60);
        assertThat(b.diasOferta("EMPRENDEDOR")).isEqualTo(30);
        assertThat(a.diasOferta("PYME")).isEqualTo(30);
        assertThat(b.diasOferta("NEGOCIO_PLUS")).isEqualTo(30);
        assertThat(a.diasOferta("OTRO")).isZero();
    }

    @Test
    @DisplayName("/public/emprende/cupos publica los dias con cupo, sin cupo y los actuales (calculados por el servidor)")
    void endpointCuposPublicaDias() {
        CupoEmprendedorService svc = mock(CupoEmprendedorService.class);
        when(svc.estadoPublico()).thenReturn(CupoEmprendedorEstado.of(70, 70, "2 meses"));
        EmprendePublicController ctl = new EmprendePublicController(svc, new PreciosPlanesConfig("5900", "12900", "24900", "crc"));
        ReflectionTestUtils.setField(ctl, "ofertaMeses", new OfertaMesesGratis(mesesCfg, new TrialEmprendedorConfig(70, 60), svc));
        Map<String, Object> m = ctl.cupos();
        assertThat(m).containsEntry("diasGratisConCupo", 60).containsEntry("diasGratisSinCupo", 30)
            .containsEntry("diasGratisActuales", 30).containsEntry("cuposGratisDisponibles", 0);
    }

    // ---------------------------------------------------------------- colones sin fraccion (ONVO)

    @Test
    @DisplayName("CRC: monto con fraccion se redondea a colones enteros half-up antes de pasar a la unidad menor (x100)")
    void redondeoCrcHalfUp() {
        PreciosPlanesConfig c = new PreciosPlanesConfig("5900.50", "12900.49", "24900.5", "crc");
        assertThat(c.precioUsd("EMPRENDEDOR")).contains(new BigDecimal("5901"));
        assertThat(c.precioUsd("PYME")).contains(new BigDecimal("12900"));
        assertThat(c.precioUsd("NEGOCIO_PLUS")).contains(new BigDecimal("24901"));
        assertThat(c.precioPublicoUsd("PYME")).contains(new BigDecimal("12900"));
        assertThat(PrecioPlanOnvo.enUnidadMenor(c.precioUsd("EMPRENDEDOR").orElseThrow())).isEqualTo(590100L);
        assertThat(PrecioPlanOnvo.enUnidadMenor(c.precioUsd("PYME").orElseThrow())).isEqualTo(1290000L);
        assertThat(PrecioPlanOnvo.enUnidadMenor(c.precioUsd("NEGOCIO_PLUS").orElseThrow())).isEqualTo(2490100L);
        // Sin fraccion: igual que antes. Un precio que redondea a 0 cuenta como sin precio.
        assertThat(new PreciosPlanesConfig("12900", "1", "1", "CRC").precioUsd("EMPRENDEDOR")).contains(new BigDecimal("12900"));
        assertThat(new PreciosPlanesConfig("0.4", "1", "1", "crc").precioUsd("EMPRENDEDOR")).isEmpty();
    }

    @Test
    @DisplayName("USD: los montos no se tocan (centavos intactos)")
    void usdSinCambios() {
        PreciosPlanesConfig c = new PreciosPlanesConfig("9.99", "24.50", "49", "usd");
        assertThat(c.precioUsd("EMPRENDEDOR")).contains(new BigDecimal("9.99"));
        assertThat(c.precioUsd("PYME")).contains(new BigDecimal("24.50"));
        assertThat(PrecioPlanOnvo.enUnidadMenor(c.precioUsd("EMPRENDEDOR").orElseThrow())).isEqualTo(999L);
        assertThat(PrecioPlanOnvo.enUnidadMenor(c.precioUsd("PYME").orElseThrow())).isEqualTo(2450L);
    }

    // ---------------------------------------------------------------- migracion

    @Test
    @DisplayName("V266: backfill idempotente sin INSERT ni DDL destructivo; espejo en Actualizado.sql")
    void migracionV266() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V266__meses_gratis_backfill_emprendedor.sql")).lines()
            .filter(l -> !l.trim().startsWith("--")).reduce("", (a, b) -> a + b + "\n").toUpperCase();
        assertThat(sql).contains("UPDATE HOT_CLICK_EMPRESA_TB").contains("PRIMER_MES_GRATIS_USADO_EN IS NULL")
            .doesNotContain("INSERT").doesNotContain("DROP ").doesNotContain("DELETE ").doesNotContain("TRUNCATE");
        assertThat(Files.readString(Path.of("Actualizado.sql"))).contains("V266").contains("p.nombre = 'EMPRENDEDOR'");
        assertThat(sql).doesNotContain("ONVO_SUBSCRIPTION_ID");
    }
}
