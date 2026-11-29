package com.hotclick.service.contador;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import com.hotclick.service.ai.UsoTokens;
import com.hotclick.service.contador.ComprasFiscalesProvider.ResumenCompras;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * QA Contador IA (PR #677) sobre Postgres 18 real (Testcontainers). Cubre lo que H2 no puede ejecutar
 * ({@code ON CONFLICT}, {@code RETURNING}, {@code FOR UPDATE} con concurrencia, {@code ::int}): idempotencia de los
 * avisos, límite diario exacto, tope de costo, bitácora del chat, cambios de configuración y ventas desde comprobantes.
 * En CI (CI=true) es obligatorio Docker; en local sin Docker se salta.
 */
@DisplayName("QA Contador IA sobre Postgres real: avisos idempotentes, cupo del chat, configuración y ventas")
class ContadorQaPostgresTest {

    private static PostgreSQLContainer<?> pg;
    private static DriverManagerDataSource ds;
    private static JdbcTemplate jdbc;
    private static final LocalDate HOY = LocalDate.of(2026, 11, 13);
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeAll
    static void arrancar() throws Exception {
        boolean docker = DockerClientFactory.instance().isDockerAvailable();
        if (!docker && "true".equalsIgnoreCase(System.getenv("CI"))) {
            throw new IllegalStateException("CI sin Docker: ContadorQaPostgresTest no puede correr");
        }
        assumeTrue(docker, "Docker no disponible: QA del Contador sobre Postgres no corrido");
        pg = new PostgreSQLContainer<>(DockerImageName.parse("postgres:18-alpine").asCompatibleSubstituteFor("postgres"));
        pg.start();
        ds = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
        jdbc = new JdbcTemplate(ds);
        // Esquema mínimo previo a V263 (la fila única de reglas fiscales y los comprobantes), luego V263 tal cual.
        jdbc.execute("CREATE TABLE hot_click_config_fiscal_tb (id BIGINT PRIMARY KEY, regimen_hotclick VARCHAR(20) NOT NULL "
            + "DEFAULT 'SIMPLIFICADO', extra_no_inscrito_pct NUMERIC(5,2) NOT NULL DEFAULT 14, dias_enviar_factura INTEGER NOT NULL "
            + "DEFAULT 7, onvo_pago_minimo_crc INTEGER NOT NULL DEFAULT 20000, onvo_costo_pago_crc INTEGER NOT NULL DEFAULT 0)");
        jdbc.execute("CREATE TABLE hot_click_comprobante_fiscal_tb (id_comprobante BIGSERIAL PRIMARY KEY, fk_id_empresa BIGINT NOT NULL, "
            + "tipo VARCHAR(2) NOT NULL, estado VARCHAR(20) NOT NULL, ambiente VARCHAR(4) NOT NULL, moneda VARCHAR(3), "
            + "fecha_emision TIMESTAMP NOT NULL, total_neto NUMERIC(18,5), total_impuesto NUMERIC(18,5))");
        String v263 = new ClassPathResource("db/migration/V263__contador_ia.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(v263);
        jdbc.execute(v263); // idempotente: la segunda pasada no falla
    }

    @AfterAll
    static void parar() {
        if (pg != null) pg.stop();
    }

    @BeforeEach
    void limpiar() {
        jdbc.execute("TRUNCATE hot_click_contador_aviso_tb, hot_click_contador_consulta_tb, hot_click_contador_param_tb, "
            + "hot_click_comprobante_fiscal_tb RESTART IDENTITY");
        jdbc.update("DELETE FROM hot_click_config_fiscal_tb");
    }

    private static ConfiguracionFiscalService.Reglas reglas(String regimen) {
        var d = ConfiguracionFiscalService.DEFAULTS;
        return new ConfiguracionFiscalService.Reglas(regimen, d.extraNoInscritoPct(), d.diasEnviarFactura(),
            d.onvoPagoMinimoCrc(), d.onvoCostoPagoCrc());
    }

    private static long cuenta(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    // ── 2. Avisos: idempotencia real con ON CONFLICT ────────────────────────

    @Test
    @DisplayName("El job de avisos corrido dos veces el mismo día (y al día siguiente) no duplica avisos")
    void avisosIdempotentes() {
        ConfiguracionFiscalService config = mock(ConfiguracionFiscalService.class);
        when(config.reglas()).thenReturn(reglas("TRADICIONAL"));
        var svc = new ContadorAvisosService(jdbc, config, new ContadorParametrosService(jdbc));
        int primera = svc.generar(HOY); // viernes 13/11/2026: el 150 del domingo 15 corre al lunes 16
        assertThat(primera).isPositive();
        long filas = cuenta("SELECT COUNT(*) FROM hot_click_contador_aviso_tb");
        assertThat(filas).isEqualTo(primera);
        assertThat(cuenta("SELECT COUNT(*) FROM hot_click_contador_aviso_tb WHERE clave = 'F150:2026-11-15' "
            + "AND vence_el = DATE '2026-11-16'")).isEqualTo(1);
        assertThat(svc.generar(HOY)).isZero();
        assertThat(svc.generar(HOY.plusDays(1))).isZero();
        assertThat(cuenta("SELECT COUNT(*) FROM hot_click_contador_aviso_tb")).isEqualTo(filas);
        assertThat(cuenta("SELECT COUNT(*) FROM (SELECT clave FROM hot_click_contador_aviso_tb GROUP BY clave HAVING COUNT(*) > 1) d"))
            .isZero();
        // sinLeer y marcarLeido funcionan sobre la tabla real.
        assertThat(svc.sinLeer()).isGreaterThanOrEqualTo(0);
        long id = (Long) svc.listar().get(0).get("id");
        svc.marcarLeido(id);
        assertThat(cuenta("SELECT COUNT(*) FROM hot_click_contador_aviso_tb WHERE id = ? AND leido", id)).isEqualTo(1);
    }

    // ── 5. Cupo del chat: límite exacto, tope de costo y concurrencia ───────

    private ContadorCupoService cupo() { return new ContadorCupoService(jdbc); }

    private ContadorCupoService.Reserva reservar(long admin, int limite, String tope, String costo) {
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        return tx.execute(s -> cupo().reservar(admin, "¿Cuánto IVA pago?", HOY, HOY.atTime(10, 0), limite,
            new BigDecimal(tope), new BigDecimal(costo)));
    }

    private void previas(long admin, int n, String estado, LocalDateTime cuando, String costo) {
        for (int i = 0; i < n; i++) {
            jdbc.update("INSERT INTO hot_click_contador_consulta_tb (admin_id, creado_en, pregunta, estado, costo_usd) "
                + "VALUES (?, ?, 'previa', ?, ?)", admin, cuando, estado, new BigDecimal(costo));
        }
    }

    @Test
    @DisplayName("Límite diario exacto de 30: con 29 hay cupo (restan 1), con 30 no; por ADMIN y solo del día")
    void limiteExacto30() {
        previas(1, 25, "OK", HOY.atTime(8, 0), "0");
        previas(1, 4, "ERROR", HOY.atTime(9, 0), "0");
        previas(1, 50, "OK", HOY.minusDays(1).atTime(23, 59), "0");    // ayer: no cuenta
        previas(1, 10, "LIMITE_DIA", HOY.atTime(9, 30), "0");         // rechazos: no cuentan
        var r = reservar(1, 30, "20.00", "0.05");
        assertThat(r.ok()).isTrue();
        assertThat(r.restantesHoy()).isEqualTo(1);
        var bloqueada = reservar(1, 30, "20.00", "0.05");              // la PENDIENTE recién creada ya cuenta
        assertThat(bloqueada.ok()).isFalse();
        assertThat(bloqueada.rechazo()).isEqualTo("LIMITE_DIA");
        assertThat(reservar(2, 30, "20.00", "0.05").ok()).as("otro ADMIN tiene su propio cupo").isTrue();
    }

    @Test
    @DisplayName("Tope mensual: gasto + reserva igual al tope pasa; un centavo más bloquea; tope 0 bloquea siempre")
    void topeCosto() {
        previas(1, 1, "OK", HOY.withDayOfMonth(1).atStartOfDay(), "19.95");
        previas(1, 1, "OK", HOY.minusMonths(1).atTime(12, 0), "500");  // mes anterior: no cuenta
        assertThat(reservar(1, 30, "20.00", "0.05").ok()).isTrue();     // 19,95 + 0,05 = 20,00
        var r = reservar(1, 30, "20.00", "0.01");
        assertThat(r.ok()).isFalse();
        assertThat(r.rechazo()).isEqualTo("TOPE_MES");
        jdbc.execute("TRUNCATE hot_click_contador_consulta_tb");
        assertThat(reservar(1, 30, "0.00", "0.000001").rechazo()).isEqualTo("TOPE_MES");
    }

    @Test
    @DisplayName("Concurrencia: 8 preguntas simultáneas con 1 cupo restante → exactamente 1 pasa")
    void concurrencia() throws Exception {
        previas(1, 29, "OK", HOY.atTime(8, 0), "0");
        ExecutorService ex = Executors.newFixedThreadPool(8);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Callable<Boolean>> tareas = java.util.Collections.nCopies(8, () -> {
                salida.await();
                return reservar(1, 30, "20.00", "0.05").ok();
            });
            List<Future<Boolean>> fs = tareas.stream().map(ex::submit).toList();
            salida.countDown();
            long ok = 0;
            for (Future<Boolean> f : fs) if (f.get()) ok++;
            assertThat(ok).isEqualTo(1);
        } finally {
            ex.shutdownNow();
        }
        assertThat(cuenta("SELECT COUNT(*) FROM hot_click_contador_consulta_tb WHERE estado = 'PENDIENTE'")).isEqualTo(1);
    }

    // ── 5 + 6. Chat con IA simulada sobre la bitácora real ──────────────────

    private ContadorChatService chat(ContadorClaudeClient claude, AuditoriaAdminRegistroService auditoria) {
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.isAdminIT()).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(false);
        when(scope.idActorAuditoria()).thenReturn(7L);
        ConfiguracionFiscalService reglasSvc = new ConfiguracionFiscalService(jdbc);
        ContadorAjustesService ajustes = new ContadorAjustesService(jdbc);
        ContadorHerramientas h = new ContadorHerramientas(mock(VentasFiscalesService.class), mock(ComprasFiscalesProvider.class),
            mock(ContadorFiscalService.class), new ContadorParametrosService(jdbc), ajustes, mock(ContadorNormativaService.class),
            reglasSvc, mapper);
        // Sin proxy de Spring: la reserva corre en autocommit (la concurrencia se prueba aparte con transacción).
        return new ContadorChatService(new ContadorAcceso(scope), claude, h, ajustes, cupo(), auditoria,
            mock(ClaudeUsoRegistrador.class), mapper, 700);
    }

    private ContadorClaudeClient claude(String json) throws Exception {
        ContadorClaudeClient c = mock(ContadorClaudeClient.class);
        when(c.disponible()).thenReturn(true);
        when(c.modelo()).thenReturn("claude-haiku-4-5-20251001");
        var content = mapper.readTree(mapper.writeValueAsString(List.of(Map.of("type", "text", "text", json))));
        when(c.enviar(anyString(), anyList(), anyList(), anyInt()))
            .thenReturn(new ContadorClaudeClient.Turno(content, "end_turn", UsoTokens.de(300, 120)));
        return c;
    }

    @Test
    @DisplayName("Chat: la bitácora guarda pregunta, respuesta, fuente, nivel y costo real; la auditoría se escribe")
    void chatBitacora() throws Exception {
        var auditoria = mock(AuditoriaAdminRegistroService.class);
        var claude = claude("{\"respuesta\":\"Vence el 16.\",\"fuente\":\"Calendario\",\"confianza\":\"Seguro\"}");
        var r = chat(claude, auditoria).preguntar("¿Cuándo vence el 150?", LocalDate.now(com.hotclick.utils.Constants.ZONA_CR));
        assertThat(r.estado()).isEqualTo("OK");
        assertThat(r.fuente()).isEqualTo("Calendario");
        assertThat(r.confianza()).isEqualTo(ContadorChatService.VERIFICAR); // sin normativa citada no hay «Seguro»
        var fila = jdbc.queryForMap("SELECT admin_id, pregunta, respuesta, fuente, confianza, estado, tokens_entrada, "
            + "tokens_salida, costo_usd FROM hot_click_contador_consulta_tb");
        assertThat(fila.get("admin_id")).isEqualTo(7L);
        assertThat(fila.get("pregunta")).isEqualTo("¿Cuándo vence el 150?");
        assertThat(fila.get("respuesta")).isEqualTo("Vence el 16.");
        assertThat(fila.get("fuente")).isEqualTo("Calendario");
        assertThat(fila.get("confianza")).isEqualTo("Verificar");
        assertThat(fila.get("estado")).isEqualTo("OK");
        assertThat(fila.get("tokens_entrada")).isEqualTo(300);
        assertThat((BigDecimal) fila.get("costo_usd")).isPositive().isLessThan(new BigDecimal("0.01"));
        verify(auditoria).registrar(eq("CONTADOR_IA_PREGUNTA"), eq("CONTADOR_IA"), any(), any(), org.mockito.ArgumentMatchers.contains("estado=OK"));
    }

    @Test
    @DisplayName("Configuración editable reflejada en el chat: límite diario 2 → la 3.ª no llama a la IA; tope 0 → bloquea")
    void chatConAjustes() throws Exception {
        LocalDate hoy = LocalDate.now(com.hotclick.utils.Constants.ZONA_CR);
        new ContadorAjustesService(jdbc).actualizar(new ContadorAjustesService.Ajustes(462_200, new BigDecimal("20.00"), 2));
        var claude = claude("{\"respuesta\":\"Ok.\",\"fuente\":\"x\",\"confianza\":\"Verificar\"}");
        var auditoria = mock(AuditoriaAdminRegistroService.class);
        var svc = chat(claude, auditoria);
        assertThat(svc.preguntar("Una", hoy).restantesHoy()).isEqualTo(1);
        assertThat(svc.preguntar("Dos", hoy).restantesHoy()).isZero();
        var tercera = svc.preguntar("Tres", hoy);
        assertThat(tercera.estado()).isEqualTo("LIMITE_DIA");
        assertThat(tercera.confianza()).isEqualTo(ContadorChatService.NO_SE);
        verify(claude, times(2)).enviar(anyString(), anyList(), anyList(), anyInt());
        verify(auditoria, times(3)).registrar(eq("CONTADOR_IA_PREGUNTA"), any(), any(), any(), anyString());

        new ContadorAjustesService(jdbc).actualizar(new ContadorAjustesService.Ajustes(462_200, new BigDecimal("0.00"), 500));
        var claude2 = claude("{}");
        assertThat(chat(claude2, auditoria).preguntar("Cuatro", hoy).estado()).isEqualTo("TOPE_MES");
        verify(claude2, never()).enviar(anyString(), anyList(), anyList(), anyInt());
        assertThat(cuenta("SELECT COUNT(*) FROM hot_click_contador_consulta_tb")).isEqualTo(4);
    }

    // ── 6. Parámetros y ajustes: upsert real y efecto en los cálculos ───────

    @Test
    @DisplayName("Parámetros: el upsert guarda, sobrescribe y se refleja en la cuota del RTS; salario base cambia el tope")
    void parametrosReflejados() {
        var parametros = new ContadorParametrosService(jdbc);
        var ajustes = new ContadorAjustesService(jdbc);
        ConfiguracionFiscalService config = new ConfiguracionFiscalService(jdbc);
        ComprasFiscalesProvider compras = mock(ComprasFiscalesProvider.class);
        ResumenCompras[] anio = new ResumenCompras[12];
        Arrays.fill(anio, ResumenCompras.SIN_DATOS);
        anio[6] = new ResumenCompras(0, 10_000_000, 0, true);
        when(compras.anio(2026)).thenReturn(anio);
        RecargosCobradosProvider recargos = mock(RecargosCobradosProvider.class);
        when(recargos.cobradoEnMes(any())).thenReturn(java.util.OptionalLong.empty());
        var fiscal = new ContadorFiscalService(config, ajustes, parametros, new VentasFiscalesService(jdbc), compras, recargos);

        @SuppressWarnings("unchecked")
        Map<String, Object> t = (Map<String, Object>) ((Map<String, Object>) fiscal.esteMes(LocalDate.of(2026, 10, 5)).get("rts"))
            .get("trimestreADeclarar");
        assertThat(t.get("mensaje")).isEqualTo("Configurá el factor (Decreto 25514-H)");

        parametros.actualizar(Map.of(ContadorParametrosService.RTS_FACTOR_IVA_4719, "0.02",
            ContadorParametrosService.RTS_FACTOR_RENTA_4719, "0.01"));
        parametros.actualizar(Map.of(ContadorParametrosService.RTS_FACTOR_IVA_4719, "0.03")); // sobrescribe
        assertThat(cuenta("SELECT COUNT(*) FROM hot_click_contador_param_tb")).isEqualTo(2);
        @SuppressWarnings("unchecked")
        Map<String, Object> rts = (Map<String, Object>) fiscal.esteMes(LocalDate.of(2026, 10, 5)).get("rts");
        @SuppressWarnings("unchecked")
        Map<String, Object> t2 = (Map<String, Object>) rts.get("trimestreADeclarar");
        assertThat(t2.get("cuotaIva")).isEqualTo(300_000L);
        assertThat(t2.get("cuotaRenta")).isEqualTo(100_000L);

        ajustes.actualizar(new ContadorAjustesService.Ajustes(500_000, new BigDecimal("15.50"), 40));
        assertThat(ajustes.ajustes()).isEqualTo(new ContadorAjustesService.Ajustes(500_000, new BigDecimal("15.50"), 40));
        @SuppressWarnings("unchecked")
        Map<String, Object> prog = (Map<String, Object>) ((Map<String, Object>) fiscal.esteMes(LocalDate.of(2026, 10, 5))
            .get("rts")).get("progresoTope");
        assertThat(prog.get("tope")).isEqualTo(93_000_000L);
        // El CHECK de la base respalda la validación del servicio.
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.update("UPDATE hot_click_config_fiscal_tb SET limite_preguntas_dia = 0 WHERE id = 1"))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    // ── 1. Ventas del mes desde comprobantes reales ─────────────────────────

    private void comprobante(long empresa, String tipo, String estado, String ambiente, String moneda, LocalDateTime f,
                             long neto, long iva) {
        jdbc.update("INSERT INTO hot_click_comprobante_fiscal_tb (fk_id_empresa, tipo, estado, ambiente, moneda, fecha_emision, "
            + "total_neto, total_impuesto) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", empresa, tipo, estado, ambiente, moneda, f, neto, iva);
    }

    @Test
    @DisplayName("Ventas de octubre 2026 desde comprobantes: suman FE/TE, restan NC y excluyen otros negocios, pruebas y USD")
    void ventasDesdeComprobantes() {
        LocalDateTime oct = LocalDateTime.of(2026, 10, 10, 12, 0);
        comprobante(1, "01", "ACEPTADO", "PROD", "CRC", oct, 1_000_000, 130_000);
        comprobante(1, "04", "ACEPTADO", "PROD", null, oct.plusDays(5), 500_000, 65_000);
        comprobante(1, "03", "ACEPTADO", "PROD", "CRC", oct.plusDays(6), 100_000, 13_000);           // nota de crédito
        comprobante(1, "01", "RECHAZADO", "PROD", "CRC", oct, 9_999_999, 1);
        comprobante(1, "01", "ACEPTADO", "STAG", "CRC", oct, 9_999_999, 1);
        comprobante(1, "01", "ACEPTADO", "PROD", "USD", oct, 9_999_999, 1);
        comprobante(2, "01", "ACEPTADO", "PROD", "CRC", oct, 9_999_999, 1);                        // otro negocio
        comprobante(1, "01", "ACEPTADO", "PROD", "CRC", LocalDateTime.of(2026, 10, 31, 23, 59), 10, 1);
        comprobante(1, "01", "ACEPTADO", "PROD", "CRC", LocalDateTime.of(2026, 11, 1, 0, 0), 7, 1);
        comprobante(1, "01", "ACEPTADO", "PROD", "CRC", LocalDateTime.of(2025, 10, 10, 0, 0), 9_999_999, 1);
        var v = new VentasFiscalesService(jdbc);
        var octubre = v.mes(2026, 10);
        assertThat(octubre.base()).isEqualTo(1_400_010L);
        assertThat(octubre.iva()).isEqualTo(182_001L);
        assertThat(octubre.comprobantes()).isEqualTo(4);
        assertThat(v.mes(2026, 11).base()).isEqualTo(7L);
        assertThat(VentasFiscalesService.totalBase(v.delAnio(2026))).isEqualTo(1_400_017L);
    }
}
