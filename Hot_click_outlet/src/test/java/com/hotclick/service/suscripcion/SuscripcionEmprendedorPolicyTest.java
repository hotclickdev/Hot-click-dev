package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class SuscripcionEmprendedorPolicyTest {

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
        assertFalse(SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, LocalDate.of(2026, 1, 31).plusDays(29), 30));
        assertTrue(SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, LocalDate.of(2026, 1, 31).plusDays(30), 30));
        assertTrue(SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, LocalDate.of(2026, 1, 31).plusDays(31), 30));
        assertFalse(SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, LocalDate.of(2026, 1, 30), 30));
    }

    @Test
    void usaFechaDeRegistroSiNoHayAprobacionYNadaSinFechas() {
        Empresa e = emprendedor(LocalDate.of(2026, 2, 1));
        e.setFechaAprobacion(null);
        assertNull(SuscripcionEmprendedorPolicy.cobroCorrespondeDesde(e, 30));
        assertFalse(SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, LocalDate.of(2030, 1, 1), 30)); // fail-closed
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
        assertFalse(SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, LocalDate.of(2026, 6, 1), 30));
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
}
