package com.hotclick.service.contador;

import com.hotclick.service.contador.ComprasFiscalesProvider.ResumenCompras;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * QA Contador IA (PR #677): cálculos por régimen con datos del mes, bordes de renta, calendario 2026-2027, calculadora
 * y validación de la configuración editable. Puro (sin base): la parte SQL está en ContadorQaPostgresTest.
 */
@DisplayName("QA Contador IA: cálculos por régimen, renta en los bordes, calendario, calculadora y configuración")
class ContadorQaCalculosTest {

    private static final String JUR = ContadorParametrosService.defecto(ContadorParametrosService.RENTA_TRAMOS_JURIDICA);
    private static final String FIS = ContadorParametrosService.defecto(ContadorParametrosService.RENTA_TRAMOS_FISICA);

    private final Map<String, String> par = new LinkedHashMap<>();
    private ConfiguracionFiscalService config;
    private ContadorAjustesService ajustes;
    private VentasFiscalesService ventas;
    private ComprasFiscalesProvider compras;
    private ContadorFiscalService svc;
    private ResumenCompras[] anio2026;

    @BeforeEach
    void setUp() {
        par.putAll(new ContadorParametrosService(mock(JdbcTemplate.class)).todos());
        ContadorParametrosService parametros = mock(ContadorParametrosService.class);
        when(parametros.todos()).thenAnswer(i -> new LinkedHashMap<>(par));
        config = mock(ConfiguracionFiscalService.class);
        when(config.reglas()).thenReturn(ConfiguracionFiscalService.DEFAULTS);
        ajustes = mock(ContadorAjustesService.class);
        when(ajustes.ajustes()).thenReturn(ContadorAjustesService.DEFAULTS);
        ventas = mock(VentasFiscalesService.class);
        when(ventas.delAnio(anyInt())).thenReturn(List.of());
        compras = mock(ComprasFiscalesProvider.class);
        anio2026 = new ResumenCompras[12];
        Arrays.fill(anio2026, ResumenCompras.SIN_DATOS);
        when(compras.anio(2026)).thenAnswer(i -> anio2026.clone());
        RecargosCobradosProvider recargos = mock(RecargosCobradosProvider.class);
        when(recargos.cobradoEnMes(any())).thenReturn(OptionalLong.empty());
        svc = new ContadorFiscalService(config, ajustes, parametros, ventas, compras, recargos);
    }

    private static ConfiguracionFiscalService.Reglas reglas(String regimen) {
        var d = ConfiguracionFiscalService.DEFAULTS;
        return new ConfiguracionFiscalService.Reglas(regimen, d.extraNoInscritoPct(), d.diasEnviarFactura(),
            d.onvoPagoMinimoCrc(), d.onvoCostoPagoCrc());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> m(Object o) { return (Map<String, Object>) o; }

    // ── 1. RTS ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RTS: cuota del trimestre cerrado (jul-set) con factores configurados, IVA y renta por separado")
    void rtsCuotaConFactor() {
        anio2026[6] = new ResumenCompras(3_000_000, 1_000_000, 390_000, true);  // julio
        anio2026[7] = new ResumenCompras(2_000_000, 0, 260_000, true);          // agosto
        anio2026[8] = new ResumenCompras(0, 4_000_000, 0, true);                // setiembre
        anio2026[9] = new ResumenCompras(9_999_999, 0, 0, true);                // octubre: es del trimestre en curso
        par.put(ContadorParametrosService.RTS_FACTOR_IVA_4719, "0.025");
        par.put(ContadorParametrosService.RTS_FACTOR_RENTA_4719, "0.0125");
        var rts = m(svc.esteMes(LocalDate.of(2026, 10, 5)).get("rts"));
        var t = m(rts.get("trimestreADeclarar"));
        assertThat(t.get("trimestre")).isEqualTo(3);
        // QA-CONT-2: comprasConCredito es la base; el RTS suma base + IVA + sin crédito (IVA incluido).
        assertThat(t.get("compras")).isEqualTo(10_650_000L);
        assertThat(t.get("cuotaIva")).isEqualTo(266_250L);
        assertThat(t.get("cuotaRenta")).isEqualTo(133_125L);
        assertThat(t.get("cuotaTotal")).isEqualTo(399_375L);
        assertThat(t.get("mensaje")).isNull();
        // El factor de la otra actividad no se usa: al cambiar de actividad sin factores vuelve el aviso.
        par.put(ContadorParametrosService.RTS_ACTIVIDAD, "4741.0");
        var t2 = m(m(svc.esteMes(LocalDate.of(2026, 10, 5)).get("rts")).get("trimestreADeclarar"));
        assertThat(t2.get("cuotaTotal")).isNull();
        assertThat(t2.get("mensaje")).isEqualTo("Configurá el factor (Decreto 25514-H)");
    }

    @Test
    @DisplayName("RTS: falta solo uno de los dos factores → no calcula (no se inventa el otro)")
    void rtsUnFactor() {
        par.put(ContadorParametrosService.RTS_FACTOR_IVA_4719, "0.025");
        var t = m(m(svc.esteMes(LocalDate.of(2026, 10, 5)).get("rts")).get("trimestreADeclarar"));
        assertThat(t.get("cuotaIva")).isNull();
        assertThat(t.get("mensaje")).isEqualTo("Configurá el factor (Decreto 25514-H)");
    }

    @Test
    @DisplayName("RTS en enero: declara el T4 del año anterior")
    void rtsEnero() {
        ResumenCompras[] a2025 = new ResumenCompras[12];
        Arrays.fill(a2025, ResumenCompras.SIN_DATOS);
        a2025[11] = new ResumenCompras(0, 1_000_000, 0, true);
        when(compras.anio(2025)).thenReturn(a2025);
        when(compras.anio(2027)).thenReturn(a2025.clone());
        par.put(ContadorParametrosService.RTS_FACTOR_IVA_4719, "0.01");
        par.put(ContadorParametrosService.RTS_FACTOR_RENTA_4719, "0.01");
        var b = svc.borradorRts(LocalDate.of(2026, 1, 10), null, null);
        assertThat(b.get("periodo")).isEqualTo("2025-T4");
        assertThat(((List<?>) b.get("cajas"))).anySatisfy(c -> assertThat(m(c).get("valor")).isEqualTo(20_000L));
    }

    @ParameterizedTest(name = "compras del año {0} → {1}%, superado={2}, restante={3}")
    @CsvSource({
        "0,          0.0,   false, 85969200",
        "42984600,   50.0,  false, 42984600",
        "85969199,   100.0, false, 1",
        "85969200,   100.0, false, 0",
        "85969201,   100.0, true,  0",
        "171938400,  200.0, true,  0"})
    @DisplayName("RTS: barra de progreso al tope de 186 salarios base (₡85.969.200, IVA incluido)")
    void rtsTope(long anual, String pct, boolean superado, long restante) {
        anio2026[0] = new ResumenCompras(0, anual, 0, true);
        var p = m(m(svc.esteMes(LocalDate.of(2026, 11, 28)).get("rts")).get("progresoTope"));
        assertThat(p.get("tope")).isEqualTo(85_969_200L);
        assertThat((BigDecimal) p.get("pct")).isEqualByComparingTo(pct);
        assertThat(p.get("superado")).isEqualTo(superado);
        assertThat(p.get("restante")).isEqualTo(restante);
    }

    @Test
    @DisplayName("RTS: cuota con redondeo HALF_UP en colones y compras negativas tratadas como 0")
    void rtsRedondeo() {
        var q = ContadorCalculos.cuotaRts(333_333, new BigDecimal("0.000003"), new BigDecimal("0.0000015"));
        assertThat(q.iva()).isEqualTo(1L);      // 0,999999 → 1
        assertThat(q.renta()).isEqualTo(0L);    // 0,4999995 → 0
        assertThat(ContadorCalculos.cuotaRts(-1_000_000, new BigDecimal("0.5"), new BigDecimal("0.5")).total()).isZero();
    }

    // ── 1. Tradicional ──────────────────────────────────────────────────────

    @Test
    @DisplayName("Tradicional: IVA cobrado, crédito y a pagar del mes anterior con datos de octubre")
    void tradicionalIva() {
        when(config.reglas()).thenReturn(reglas("TRADICIONAL"));
        when(ventas.delAnio(2026)).thenReturn(List.of(
            new VentasFiscalesService.VentasMes(10, 1_400_000, 182_000, 3),
            new VentasFiscalesService.VentasMes(11, 9_000_000, 1_170_000, 9)));
        anio2026[9] = new ResumenCompras(600_000, 200_000, 78_000, true);
        var iva = m(svc.esteMes(LocalDate.of(2026, 11, 28)).get("iva"));
        assertThat(iva.get("periodo")).isEqualTo("2026-10");
        assertThat(iva.get("ventasBase")).isEqualTo(1_400_000L);
        assertThat(iva.get("ivaVentas")).isEqualTo(182_000L);
        assertThat(iva.get("ivaAcreditable")).isEqualTo(78_000L);
        assertThat(iva.get("comprasConCredito")).isEqualTo(600_000L);
        assertThat(iva.get("comprasSinCredito")).isEqualTo(200_000L);
        assertThat(iva.get("ivaAPagar")).isEqualTo(104_000L);
        assertThat(iva.get("saldoAFavor")).isEqualTo(0L);
    }

    @Test
    @DisplayName("Tradicional en enero: el período es diciembre del año anterior (se consulta ese año)")
    void tradicionalEnero() {
        when(config.reglas()).thenReturn(reglas("TRADICIONAL"));
        when(ventas.mes(2025, 12)).thenReturn(new VentasFiscalesService.VentasMes(12, 100_000, 13_000, 1));
        when(compras.mes(YearMonth.of(2025, 12))).thenReturn(new ResumenCompras(200_000, 0, 26_000, true));
        when(compras.anio(2026)).thenReturn(anio2026);
        var iva = m(svc.esteMes(LocalDate.of(2026, 1, 3)).get("iva"));
        assertThat(iva.get("periodo")).isEqualTo("2025-12");
        assertThat(iva.get("ivaAPagar")).isEqualTo(0L);
        assertThat(iva.get("saldoAFavor")).isEqualTo(13_000L);
    }

    @Test
    @DisplayName("Tradicional: el próximo vencimiento es el 150 y se corre si el 15 cae en fin de semana")
    void tradicionalProximo() {
        when(config.reglas()).thenReturn(reglas("TRADICIONAL"));
        var prox = m(svc.esteMes(LocalDate.of(2026, 11, 2)).get("proximoVencimiento"));
        assertThat(prox.get("tipo")).isEqualTo("F150");
        assertThat(prox.get("fechaNominal")).isEqualTo("2026-11-15");
        assertThat(prox.get("fecha")).isEqualTo("2026-11-16");
        assertThat(prox.get("corridoPorFinDeSemana")).isEqualTo(true);
    }

    // ── 1. Renta ────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "jurídica, renta neta {0} → {1}")
    @CsvSource({
        "0, 0", "-500, 0", "1, 0", "5621000, 281050", "5621001, 281050", "5621010, 281051",
        "8433000, 562250", "8433001, 562250", "11243000, 983750", "11243001, 983750", "12243000, 1183750"})
    @DisplayName("Renta persona jurídica en los bordes de cada tramo (5/10/15/20 %)")
    void rentaJuridicaBordes(long neta, long esperado) {
        assertThat(ContadorCalculos.rentaPorTramos(neta, ContadorParametrosService.parseTramos(JUR))).isEqualTo(esperado);
    }

    @ParameterizedTest(name = "física, renta neta {0} → {1}")
    @CsvSource({
        "6244000, 0", "6244010, 1", "8329000, 208500", "10414000, 521250", "20872000, 2612850", "20872004, 2612851",
        "21872000, 2862850"})
    @DisplayName("Renta persona física en los bordes de cada tramo (0/10/15/20/25 %)")
    void rentaFisicaBordes(long neta, long esperado) {
        assertThat(ContadorCalculos.rentaPorTramos(neta, ContadorParametrosService.parseTramos(FIS))).isEqualTo(esperado);
    }

    @ParameterizedTest(name = "ingresos {0}, {1} → supera={2}")
    @CsvSource({
        "119173999, JURIDICA, false", "119174000, JURIDICA, false", "119174001, JURIDICA, true",
        "119174001, FISICA, false", "500000000, FISICA, false"})
    @DisplayName("Umbral de ₡119.174.000: solo la persona jurídica lo supera, y solo por encima del valor exacto")
    void rentaUmbral(long brutos, String tipo, boolean supera) {
        when(ventas.delAnio(2026)).thenReturn(List.of(new VentasFiscalesService.VentasMes(3, brutos, 0, 1)));
        // Período enero-diciembre: marzo de 2026 cae dentro del período en curso.
        par.put(ContadorParametrosService.PERIODO_RENTA, "ENE_DIC");
        par.put(ContadorParametrosService.TIPO_PERSONA, tipo);
        var renta = m(svc.esteMes(LocalDate.of(2026, 11, 28)).get("renta"));
        assertThat(renta.get("superaUmbral")).isEqualTo(supera);
        assertThat(renta.get("umbral")).isEqualTo(119_174_000L);
        assertThat(renta.get("tramos")).isEqualTo("FISICA".equals(tipo) ? FIS : JUR);
    }

    // ── 2. Calendario 2026-2027 ─────────────────────────────────────────────

    private static List<ContadorCalendario.Evento> ev(String regimen, LocalDate hoy, Map<String, String> p) {
        return ContadorCalendario.eventos(regimen, hoy, 7, p);
    }

    private Map<String, String> p() { return new LinkedHashMap<>(par); }

    @Test
    @DisplayName("2026-2027, ambos regímenes: ningún vencimiento cae en sábado o domingo y el corrimiento es al lunes")
    void sinFinesDeSemana() {
        for (String reg : new String[] {ContadorCalendario.SIMPLIFICADO, ContadorCalendario.TRADICIONAL}) {
            for (LocalDate hoy = LocalDate.of(2026, 1, 1); hoy.isBefore(LocalDate.of(2027, 12, 31)); hoy = hoy.plusDays(9)) {
                for (var e : ev(reg, hoy, p())) {
                    assertThat(e.fecha().getDayOfWeek()).as(e.clave()).isNotIn(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
                    if (e.corridoPorFinDeSemana()) {
                        assertThat(e.fecha().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
                        assertThat(e.fecha()).isAfter(e.fechaNominal()).isBeforeOrEqualTo(e.fechaNominal().plusDays(2));
                    } else {
                        assertThat(e.fecha()).isEqualTo(e.fechaNominal());
                    }
                    assertThat(e.diasRestantes()).isBetween(0L, (long) ContadorCalendario.HORIZONTE_DIAS);
                }
            }
        }
    }

    @Test
    @DisplayName("Fechas concretas: 150 de mayo 2027 (sáb 15 → lun 17), informativa oct 2026 (dom 25 → lun 26)")
    void fechasConcretas() {
        var trad = ev(ContadorCalendario.TRADICIONAL, LocalDate.of(2027, 5, 1), p());
        assertThat(trad).anySatisfy(e -> {
            assertThat(e.clave()).isEqualTo("F150:2027-05-15");
            assertThat(e.fecha()).isEqualTo(LocalDate.of(2027, 5, 17));
        });
        var rts = ev(ContadorCalendario.SIMPLIFICADO, LocalDate.of(2026, 10, 1), p());
        assertThat(rts).anySatisfy(e -> {
            assertThat(e.clave()).isEqualTo("INFORMATIVA:2026-10-25");
            assertThat(e.fecha()).isEqualTo(LocalDate.of(2026, 10, 26));
        });
    }

    @Test
    @DisplayName("RTS 2027: trimestrales el 15 de enero, abril, julio y octubre; ninguna obligación de tradicional")
    void rtsTrimestrales2027() {
        var fechas = new java.util.TreeSet<LocalDate>();
        for (LocalDate hoy = LocalDate.of(2026, 12, 1); hoy.getYear() < 2028; hoy = hoy.plusMonths(1)) {
            for (var e : ev(ContadorCalendario.SIMPLIFICADO, hoy, p())) {
                assertThat(e.tipo()).isNotIn("F150", "RETENCIONES", "RENTA", "PAGO_PARCIAL");
                if (e.tipo().equals("RTS_TRIMESTRAL") && e.fechaNominal().getYear() == 2027) fechas.add(e.fechaNominal());
            }
        }
        assertThat(fechas).containsExactly(LocalDate.of(2027, 1, 15), LocalDate.of(2027, 4, 15),
            LocalDate.of(2027, 7, 15), LocalDate.of(2027, 10, 15));
    }

    @Test
    @DisplayName("Tradicional 2027: pagos parciales 31/3, 30/6, 30/9; renta OCT_SEP en diciembre y ENE_DIC el 15/3 (corrida)")
    void tradicional2027() {
        var fechas = new java.util.TreeSet<LocalDate>();
        for (LocalDate hoy = LocalDate.of(2027, 1, 1); hoy.getYear() < 2028; hoy = hoy.plusMonths(1)) {
            ev(ContadorCalendario.TRADICIONAL, hoy, p()).stream().filter(e -> e.tipo().equals("PAGO_PARCIAL"))
                .forEach(e -> fechas.add(e.fecha()));
        }
        assertThat(fechas).contains(LocalDate.of(2027, 3, 31), LocalDate.of(2027, 6, 30), LocalDate.of(2027, 9, 30));
        assertThat(ContadorCalendario.proximo(ev(ContadorCalendario.TRADICIONAL, LocalDate.of(2027, 10, 1), p()), "RENTA")
            .fechaNominal()).isEqualTo(LocalDate.of(2027, 12, 15));
        Map<String, String> eneDic = p();
        eneDic.put(ContadorParametrosService.PERIODO_RENTA, "ENE_DIC");
        var renta2026 = ContadorCalendario.proximo(ev(ContadorCalendario.TRADICIONAL, LocalDate.of(2026, 1, 10), eneDic), "RENTA");
        assertThat(renta2026.fechaNominal()).isEqualTo(LocalDate.of(2026, 3, 15));
        assertThat(renta2026.fecha()).isEqualTo(LocalDate.of(2026, 3, 16)); // domingo → lunes
    }

    @Test
    @DisplayName("Pago parcial configurado el 31-02 no revienta: se acota al último día de febrero")
    void pagoParcialFechaImposible() {
        Map<String, String> q = p();
        q.put(ContadorParametrosService.PAGOS_PARCIALES, "31-02");
        var e = ContadorCalendario.proximo(ev(ContadorCalendario.TRADICIONAL, LocalDate.of(2027, 1, 20), q), "PAGO_PARCIAL");
        assertThat(e.fechaNominal()).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    // ── 2. Avisos 3 días antes ──────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private List<Object[]> filasAviso(String regimen, LocalDate hoy) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        List<Object[]> capturadas = new java.util.ArrayList<>();
        when(jdbc.batchUpdate(anyString(), anyList())).thenAnswer(i -> {
            List<Object[]> f = (List<Object[]>) i.getArgument(1);
            capturadas.addAll(f);
            return new int[f.size()];
        });
        when(config.reglas()).thenReturn(reglas(regimen));
        ContadorParametrosService parametros = mock(ContadorParametrosService.class);
        when(parametros.todos()).thenReturn(p());
        new ContadorAvisosService(jdbc, config, parametros).generar(hoy);
        return capturadas;
    }

    @Test
    @DisplayName("Aviso del 150 corrido al lunes 16/11/2026: aparece el viernes 13 (3 días), no el jueves 12 (4 días)")
    void avisoTresDiasConCorrimiento() {
        assertThat(filasAviso("TRADICIONAL", LocalDate.of(2026, 11, 12))).noneMatch(f -> "F150".equals(f[1]));
        assertThat(filasAviso("TRADICIONAL", LocalDate.of(2026, 11, 13)))
            .anySatisfy(f -> {
                assertThat(f[0]).isEqualTo("F150:2026-11-15");
                assertThat(f[4]).isEqualTo(LocalDate.of(2026, 11, 16));
            });
        // El mismo día del vencimiento todavía avisa (0 días); al día siguiente ya no.
        assertThat(filasAviso("TRADICIONAL", LocalDate.of(2026, 11, 16))).anyMatch(f -> "F150:2026-11-15".equals(f[0]));
        assertThat(filasAviso("TRADICIONAL", LocalDate.of(2026, 11, 17))).noneMatch(f -> "F150:2026-11-15".equals(f[0]));
    }

    @Test
    @DisplayName("La clave del aviso es estable entre corridas (tipo:fecha nominal): base de la idempotencia")
    void claveEstable() {
        var a = filasAviso("TRADICIONAL", LocalDate.of(2026, 11, 13)).stream().map(f -> (String) f[0]).toList();
        var b = filasAviso("TRADICIONAL", LocalDate.of(2026, 11, 14)).stream().map(f -> (String) f[0]).toList();
        assertThat(b).containsAll(a.stream().filter(k -> k.startsWith("F150")).toList());
        assertThat(a).doesNotHaveDuplicates();
    }

    // ── 3. Calculadora ──────────────────────────────────────────────────────

    @Test
    @DisplayName("Calculadora: 0, negativos, por encima de ₡1.000.000.000 y Long.MIN/MAX se rechazan")
    void calculadoraBordes() {
        BigDecimal r = new BigDecimal("14");
        for (long precio : new long[] {0, -1, -11_300, 1_000_000_001L, Long.MAX_VALUE, Long.MIN_VALUE}) {
            assertThatThrownBy(() -> ContadorCalculos.calculadora(precio, ContadorCalculos.Vendedor.RTS, null, r))
                .as("precio " + precio).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> ContadorCalculos.calculadora(11_300, ContadorCalculos.Vendedor.INSCRITO, new BigDecimal("-0.01"), r))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContadorCalculos.calculadora(11_300, ContadorCalculos.Vendedor.INSCRITO, new BigDecimal("100.01"), r))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Calculadora: el máximo (₡1.000.000.000) no desborda y el IVA contenido es 13/113")
    void calculadoraGrande() {
        var c = ContadorCalculos.calculadora(1_000_000_000L, ContadorCalculos.Vendedor.NO_INSCRITO, null, new BigDecimal("14"));
        assertThat(c.ivaSinCredito()).isEqualTo(115_044_248L);
        assertThat(c.ivaEfectivo()).isEqualTo(115_044_248L);
        assertThat(c.recargoCubre()).isTrue();
        var ins = ContadorCalculos.calculadora(1_000_000_000L, ContadorCalculos.Vendedor.INSCRITO, new BigDecimal("100"),
            new BigDecimal("14"));
        assertThat(ins.ivaConCredito()).isEqualTo(ins.ivaSinCredito());
        assertThat(ContadorCalculos.calculadora(1, ContadorCalculos.Vendedor.RTS, null, BigDecimal.ZERO).daCredito()).isFalse();
    }

    @Test
    @DisplayName("Calculadora: vendedor por texto, sin distinguir mayúsculas; desconocido o vacío es null")
    void vendedorTexto() {
        assertThat(ContadorCalculos.vendedorDe(" no_inscrito ")).isEqualTo(ContadorCalculos.Vendedor.NO_INSCRITO);
        assertThat(ContadorCalculos.vendedorDe("")).isNull();
        assertThat(ContadorCalculos.vendedorDe(null)).isNull();
        assertThat(ContadorCalculos.vendedorDe("inscrito; DROP")).isNull();
    }

    @ParameterizedTest(name = "precio {0}")
    @CsvSource({"4", "10", "1000", "11300"})
    @DisplayName("Calculadora sin crédito: el recargo recomendado nunca es menor que el piso 13/113")
    void recomendadoNuncaBajoPiso(long precio) {
        var c = ContadorCalculos.calculadora(precio, ContadorCalculos.Vendedor.NO_INSCRITO, null, new BigDecimal("14"));
        assertThat(c.recargoRecomendadoPct()).isGreaterThanOrEqualTo(ContadorCalculos.PISO_RECARGO_SIN_CREDITO_PCT);
    }

    // ── 6. Configuración editable ───────────────────────────────────────────

    private static void rechaza(String clave, String valor) {
        var s = new ContadorParametrosService(mock(JdbcTemplate.class));
        assertThatThrownBy(() -> s.actualizar(Map.of(clave, valor))).as(clave + "=" + valor)
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Parámetros: negativos, absurdos y mal formados se rechazan antes de tocar la base")
    void parametrosInvalidos() {
        rechaza(ContadorParametrosService.RTS_FACTOR_IVA_4719, "-0.01");
        rechaza(ContadorParametrosService.RTS_FACTOR_IVA_4719, "1.5");
        rechaza(ContadorParametrosService.RTS_FACTOR_RENTA_4741, "1e-3");
        rechaza(ContadorParametrosService.RTS_FACTOR_RENTA_4741, "0,5");
        rechaza(ContadorParametrosService.RTS_DIA_LIMITE, "0");
        rechaza(ContadorParametrosService.RTS_DIA_LIMITE, "29");
        rechaza(ContadorParametrosService.DIA_INFORMATIVA, "-25");
        rechaza(ContadorParametrosService.DIA_RETENCIONES, "31");
        rechaza(ContadorParametrosService.RENTA_UMBRAL, "-1");
        rechaza(ContadorParametrosService.RENTA_UMBRAL, "0");
        rechaza(ContadorParametrosService.RENTA_UMBRAL, "99999999999999");
        rechaza(ContadorParametrosService.RENTA_TASA_SOBRE_UMBRAL, "0");
        rechaza(ContadorParametrosService.RENTA_TASA_SOBRE_UMBRAL, "101");
        rechaza(ContadorParametrosService.PAGOS_PARCIALES_PCT, "-25");
        rechaza(ContadorParametrosService.RENTA_TRAMOS_JURIDICA, "5621000:5;5621000:10;:20");   // no ascendente
        rechaza(ContadorParametrosService.RENTA_TRAMOS_JURIDICA, "5621000:-5;:20");             // tasa negativa
        rechaza(ContadorParametrosService.RENTA_TRAMOS_JURIDICA, "5621000:150;:20");            // tasa > 99,99
        rechaza(ContadorParametrosService.RENTA_TRAMOS_JURIDICA, "5621000:5");                  // sin tramo final
        rechaza(ContadorParametrosService.RENTA_TRAMOS_FISICA, "");
        rechaza(ContadorParametrosService.PAGOS_PARCIALES, "32-01");
        rechaza(ContadorParametrosService.PAGOS_PARCIALES, "31-13");
        rechaza(ContadorParametrosService.TIPO_PERSONA, "juridica");
        rechaza(ContadorParametrosService.RTS_FORMULARIO, "<script>alert(1)</script>");
        rechaza(ContadorParametrosService.RTS_FORMULARIO, "D-105'; DROP TABLE x;--");
    }

    @Test
    @DisplayName("Ajustes: salario base, tope de IA y límite diario fuera de rango se rechazan")
    void ajustesInvalidos() {
        BigDecimal t = new BigDecimal("20.00");
        for (var a : List.of(new ContadorAjustesService.Ajustes(-462_200, t, 30), new ContadorAjustesService.Ajustes(99_999, t, 30),
            new ContadorAjustesService.Ajustes(5_000_001, t, 30), new ContadorAjustesService.Ajustes(462_200, new BigDecimal("-0.01"), 30),
            new ContadorAjustesService.Ajustes(462_200, new BigDecimal("10000.01"), 30),
            new ContadorAjustesService.Ajustes(462_200, new BigDecimal("1.001"), 30), new ContadorAjustesService.Ajustes(462_200, null, 30),
            new ContadorAjustesService.Ajustes(462_200, t, 0), new ContadorAjustesService.Ajustes(462_200, t, 501),
            new ContadorAjustesService.Ajustes(462_200, t, -30))) {
            assertThatThrownBy(() -> ContadorAjustesService.validar(a)).as(a.toString()).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(ContadorAjustesService.validar(new ContadorAjustesService.Ajustes(462_200, new BigDecimal("0"), 1)).topeIaMesUsd())
            .isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Los cambios de configuración se reflejan en los cálculos: salario base → tope; tramos → renta; umbral → barra")
    void cambiosSeReflejan() {
        when(ajustes.ajustes()).thenReturn(new ContadorAjustesService.Ajustes(500_000, new BigDecimal("20.00"), 30));
        var p = m(m(svc.esteMes(LocalDate.of(2026, 11, 28)).get("rts")).get("progresoTope"));
        assertThat(p.get("tope")).isEqualTo(93_000_000L);

        when(ventas.delAnio(2026)).thenReturn(List.of(new VentasFiscalesService.VentasMes(3, 60_000_000, 0, 1)));
        par.put(ContadorParametrosService.RENTA_UMBRAL, "120000000");
        par.put(ContadorParametrosService.PERIODO_RENTA, "ENE_DIC");
        var renta = m(svc.esteMes(LocalDate.of(2026, 11, 28)).get("renta"));
        assertThat((BigDecimal) m(renta.get("progreso")).get("pct")).isEqualByComparingTo("50.0");

        par.put(ContadorParametrosService.RENTA_TRAMOS_JURIDICA, "1000000:7;:21");
        renta = m(svc.esteMes(LocalDate.of(2026, 11, 28)).get("renta"));
        assertThat((List<?>) renta.get("tramosDetalle")).hasSize(2);
        assertThat(ContadorCalculos.rentaPorTramos(2_000_000, ContadorParametrosService.parseTramos("1000000:7;:21")))
            .isEqualTo(280_000L);
    }
}
