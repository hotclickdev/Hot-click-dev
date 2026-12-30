package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class SuscripcionEmprendedorPolicyTest {

    private static final SuscripcionEmprendedorConfig CFG = new SuscripcionEmprendedorConfig(true, 5000, 30, 10, false);

    private static Empresa emprendedor(LocalDate alta) {
        Empresa e = new Empresa();
        e.setPlanSaas("EMPRENDEDOR");
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("ACTIVO");
        e.setFechaAprobacion(alta.atTime(10, 0));
        return e;
    }

    @Test
    void mesDeGraciaDia29NoCobraDia30SiDia31SiYAntesNo() {
        Empresa e = emprendedor(LocalDate.of(2026, 1, 31)); // enero de 31 días: no depende del largo del mes
        assertFalse(SuscripcionEmprendedorPolicy.debeProgramarCobro(e, LocalDate.of(2026, 1, 31).plusDays(29), CFG, false));
        assertTrue(SuscripcionEmprendedorPolicy.debeProgramarCobro(e, LocalDate.of(2026, 1, 31).plusDays(30), CFG, false));
        assertTrue(SuscripcionEmprendedorPolicy.debeProgramarCobro(e, LocalDate.of(2026, 1, 31).plusDays(31), CFG, false));
        assertFalse(SuscripcionEmprendedorPolicy.debeProgramarCobro(e, LocalDate.of(2026, 1, 30), CFG, false));
    }

    @Test
    void usaFechaDeRegistroSiNoHayAprobacionYNadaSinFechas() {
        Empresa e = emprendedor(LocalDate.of(2026, 2, 1));
        e.setFechaAprobacion(null);
        assertNull(SuscripcionEmprendedorPolicy.cobroCorrespondeDesde(e, 30));
        assertFalse(SuscripcionEmprendedorPolicy.debeProgramarCobro(e, LocalDate.of(2030, 1, 1), CFG, false)); // fail-closed
        e.setFechaRegistro(LocalDateTime.of(2026, 2, 1, 8, 0));
        assertEquals(LocalDate.of(2026, 3, 3), SuscripcionEmprendedorPolicy.cobroCorrespondeDesde(e, 30));
    }

    @Test
    void soloEmprendedorSanoEsCandidato() {
        Empresa e = emprendedor(LocalDate.of(2026, 1, 1));
        assertTrue(SuscripcionEmprendedorPolicy.esCandidata(e));
        e.setPlanSaas("PYME");
        assertFalse(SuscripcionEmprendedorPolicy.esCandidata(e));
        e.setPlanSaas("EMPRENDEDOR");
        e.setEstadoEmpresa("SUSPENDIDO_IMPAGO");
        assertFalse(SuscripcionEmprendedorPolicy.esCandidata(e));
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("TRIAL");
        assertFalse(SuscripcionEmprendedorPolicy.esCandidata(e));
        e.setEstadoPlan("ACTIVO");
        e.setTrialEmprendedorPos(3);
        assertFalse(SuscripcionEmprendedorPolicy.esCandidata(e));
    }

    @Test
    void cobroYaIniciadoNoSeReinicia() {
        Empresa e = emprendedor(LocalDate.of(2026, 1, 1));
        e.setSuscripcionEmprendedorCobroDesde(LocalDate.of(2026, 2, 1));
        assertFalse(SuscripcionEmprendedorPolicy.debeProgramarCobro(e, LocalDate.of(2026, 6, 1), CFG, false));
    }

    @Test
    void diasGratisSoloLaPrimeraVez() {
        Empresa e = emprendedor(LocalDate.of(2026, 1, 1));
        assertEquals(10, SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(e, 10, false));
        assertEquals(0, SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(e, 10, true)); // ya activó/pagó antes
        e.setPrimerMesGratisUsadoEn(LocalDateTime.of(2026, 1, 20, 0, 0));
        assertEquals(0, SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(e, 10, false)); // ya usó su beneficio
        assertEquals(0, SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(emprendedor(LocalDate.of(2026, 1, 1)), 0, false));
    }

    @Test
    void dia9Dia10Dia11DeLosDiasGratis() {
        Empresa e = emprendedor(LocalDate.of(2026, 1, 1));
        LocalDate desde = LocalDate.of(2026, 3, 1);
        e.setSuscripcionEmprendedorCobroDesde(desde);
        e.setSuscripcionEmprendedorGratisHasta(desde.plusDays(9)); // 10 días: 1..10 de marzo
        // día 9 del cobro (9 de marzo): queda 1 día gratis y no se exige
        assertEquals(1, SuscripcionEmprendedorPolicy.diasGratisRestantes(e, desde.plusDays(8)));
        assertFalse(SuscripcionEmprendedorPolicy.gratisTerminado(e, desde.plusDays(8)));
        // día 10 (10 de marzo): último día gratis
        assertEquals(0, SuscripcionEmprendedorPolicy.diasGratisRestantes(e, desde.plusDays(9)));
        assertFalse(SuscripcionEmprendedorPolicy.gratisTerminado(e, desde.plusDays(9)));
        // día 11: terminó
        assertTrue(SuscripcionEmprendedorPolicy.gratisTerminado(e, desde.plusDays(10)));
    }

    @Test
    void sinDiasGratisElCobroEsInmediato() {
        Empresa e = emprendedor(LocalDate.of(2026, 1, 1));
        LocalDate desde = LocalDate.of(2026, 3, 1);
        e.setSuscripcionEmprendedorCobroDesde(desde);
        assertFalse(SuscripcionEmprendedorPolicy.gratisTerminado(e, desde.minusDays(1)));
        assertTrue(SuscripcionEmprendedorPolicy.gratisTerminado(e, desde));
    }

    @Test
    void configInvalidaSeNormalizaYSinMontoQuedaApagada() {
        SuscripcionEmprendedorConfig c = new SuscripcionEmprendedorConfig(true, 5000, -5, 999, true);
        assertEquals(0, c.diasGracia());
        assertEquals(60, c.diasGratis());
        assertFalse(new SuscripcionEmprendedorConfig(true, 0, 30, 10, false).enabled());
        assertFalse(SuscripcionEmprendedorConfig.APAGADA.enabled());
    }

    @Test
    void antiguoCobraDesdeEncendidoMasAvisoPrevioYSeProgramaDeInmediato() {
        LocalDate encendido = LocalDate.of(2026, 6, 1);
        SuscripcionEmprendedorConfig cfg = CFG.conEncendidoDesde(encendido);
        Empresa antigua = emprendedor(LocalDate.of(2025, 1, 10)); // alta muy anterior: su mes de gracia ya pasó
        assertTrue(SuscripcionEmprendedorPolicy.esAntigua(antigua, cfg));
        assertTrue(SuscripcionEmprendedorPolicy.debeProgramarCobro(antigua, encendido, cfg, false)); // aviso ya
        assertEquals(LocalDate.of(2026, 7, 1), SuscripcionEmprendedorPolicy.cobroProgramado(antigua, cfg, false)); // +30
        // alta 10 días antes del encendido: su gracia vence después del aviso previo? (alta+30 = 5 jun < 1 jul) manda el aviso
        Empresa reciente = emprendedor(encendido.minusDays(10));
        assertEquals(LocalDate.of(2026, 7, 1), SuscripcionEmprendedorPolicy.cobroProgramado(reciente, cfg, false));
        // aviso previo de 0 días: manda la gracia propia si es posterior
        SuscripcionEmprendedorConfig sinAviso = new SuscripcionEmprendedorConfig(true, 5000, 30, 10, false, 0, encendido);
        assertEquals(encendido, SuscripcionEmprendedorPolicy.cobroProgramado(antigua, sinAviso, false));
    }

    @Test
    void nuevoDespuesDelEncendidoSigueSuMesDeGraciaYNoSeProgramaAntes() {
        LocalDate encendido = LocalDate.of(2026, 6, 1);
        SuscripcionEmprendedorConfig cfg = CFG.conEncendidoDesde(encendido);
        Empresa nueva = emprendedor(encendido.plusDays(5));
        assertFalse(SuscripcionEmprendedorPolicy.esAntigua(nueva, cfg));
        assertFalse(SuscripcionEmprendedorPolicy.debeProgramarCobro(nueva, encendido.plusDays(5 + 29), cfg, false));
        assertTrue(SuscripcionEmprendedorPolicy.debeProgramarCobro(nueva, encendido.plusDays(5 + 30), cfg, false));
    }

    @Test
    void repetidoNoTieneMesDeGraciaYSeProgramaDeInmediato() {
        Empresa nueva = emprendedor(LocalDate.of(2026, 6, 10));
        assertTrue(SuscripcionEmprendedorPolicy.debeProgramarCobro(nueva, LocalDate.of(2026, 6, 10), CFG, true));
        assertEquals(LocalDate.of(2026, 6, 10), SuscripcionEmprendedorPolicy.cobroProgramado(nueva, CFG, true));
    }

    @Test
    void diasGratisParaMostrarYParaOnvoAntesDeLaFechaDeCobro() {
        Empresa e = emprendedor(LocalDate.of(2025, 1, 1));
        LocalDate desde = LocalDate.of(2026, 7, 1);
        e.setSuscripcionEmprendedorCobroDesde(desde);
        e.setSuscripcionEmprendedorGratisHasta(desde.plusDays(9));
        LocalDate hoy = LocalDate.of(2026, 6, 10); // aviso previo
        assertEquals(10, SuscripcionEmprendedorPolicy.diasGratisRestantes(e, hoy)); // se muestran los 10 completos
        // ONVO: el primer cobro solo después del último día gratis, nunca antes de la fecha de cobro
        assertEquals(30, SuscripcionEmprendedorPolicy.diasHastaPrimerCobro(e, hoy));
        assertFalse(SuscripcionEmprendedorPolicy.gratisTerminado(e, hoy));
    }
}
