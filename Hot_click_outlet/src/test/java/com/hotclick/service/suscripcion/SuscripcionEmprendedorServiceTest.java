package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import com.hotclick.model.Suscripcion;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.SuscripcionEmprendedorRepository;
import com.hotclick.repository.SuscripcionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SuscripcionEmprendedorServiceTest {

    private static final ZoneId CR = ZoneId.of("America/Costa_Rica");
    private SuscripcionEmprendedorConfigLector lector;
    private SuscripcionEmprendedorRepository repo;
    private EmpresaRepository empresaRepo;
    private SuscripcionRepository subRepo;
    private PreciosPlanesConfig precios;
    private SuscripcionEmprendedorService servicio;
    private LocalDate hoy;

    @BeforeEach
    void init() {
        lector = mock(SuscripcionEmprendedorConfigLector.class);
        repo = mock(SuscripcionEmprendedorRepository.class);
        empresaRepo = mock(EmpresaRepository.class);
        subRepo = mock(SuscripcionRepository.class);
        precios = new PreciosPlanesConfig("5000", "12900", "28900", "crc");
        hoy = LocalDate.of(2026, 3, 15);
        Clock reloj = Clock.fixed(hoy.atTime(12, 0).atZone(CR).toInstant(), CR);
        servicio = new SuscripcionEmprendedorService(lector, repo, empresaRepo, subRepo,
            new SuscripcionEmprendedorCobroTx(repo, empresaRepo, subRepo), precios, reloj);
    }

    private static Empresa emprendedor(Long id, LocalDate alta) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setPlanSaas("EMPRENDEDOR");
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("ACTIVO");
        e.setFechaAprobacion(alta.atTime(9, 0));
        return e;
    }

    private void config(boolean on, boolean exigir) {
        when(lector.leer()).thenReturn(new SuscripcionEmprendedorConfig(on, 5000, 30, 10, exigir, 30, hoy.minusDays(365)));
    }

    @Test
    void interruptorApagadoNoHaceNadaNiMuestraNada() {
        config(false, true);
        assertEquals(new SuscripcionEmprendedorService.Resultado(0, 0), servicio.procesar());
        assertNull(servicio.aviso(1L));
        verifyNoInteractions(repo);
        assertEquals(-1, servicio.diasGratisParaAlta(emprendedor(1L, hoy.minusDays(90))));
    }

    @Test
    void jobMarcaInicioConDiezDiasGratisYEsIdempotente() {
        config(true, false);
        Empresa e = emprendedor(1L, hoy.minusDays(40));
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        when(subRepo.findActivaByEmpresaId(1L)).thenReturn(Optional.empty());
        when(repo.marcarInicioCobro(eq(1L), any(), any())).thenReturn(1, 0);
        assertEquals(1, servicio.procesar().iniciados());
        // cobro tardío (corresponde hace 10 días): arranca HOY y los 10 días gratis terminan hoy+9
        verify(repo).marcarInicioCobro(1L, hoy, hoy.plusDays(9));
        // segunda corrida: la marca condicional no escribe (0 filas)
        assertEquals(0, servicio.procesar().iniciados());
    }

    @Test
    void antesDelMesNoSeMarcaNada() {
        config(true, false);
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(emprendedor(1L, hoy.minusDays(29))));
        assertEquals(0, servicio.procesar().iniciados());
        verify(repo, never()).marcarInicioCobro(any(), any(), any());
    }

    @Test
    void nuncaProgramaAQuienYaTieneSuscripcionVigente() {
        config(true, false);
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(emprendedor(1L, hoy.minusDays(60))));
        when(subRepo.findActivaByEmpresaId(1L)).thenReturn(Optional.of(new Suscripcion()));
        assertEquals(0, servicio.procesar().iniciados());
        verify(repo, never()).marcarInicioCobro(any(), any(), any());
    }

    @Test
    void quienBajoDePymeOPlusSiPagaPeroSinDiasGratis() {
        config(true, false);
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(2L));
        when(empresaRepo.findByIdForUpdate(2L)).thenReturn(Optional.of(emprendedor(2L, hoy.minusDays(60))));
        when(subRepo.findActivaByEmpresaId(2L)).thenReturn(Optional.empty());
        when(subRepo.tuvoPlanDePago(2L)).thenReturn(true);
        when(repo.marcarInicioCobro(any(), any(), any())).thenReturn(1);
        assertEquals(1, servicio.procesar().iniciados());
        verify(repo).marcarInicioCobro(2L, hoy, null); // paga desde hoy, sin gratis
    }

    @Test
    void reRegistroConLaMismaCedulaNoRecibeGraciaNiDiasGratis() {
        config(true, false);
        Empresa nueva = emprendedor(3L, hoy.minusDays(2)); // solo 2 días de alta: sin repetición no se programaría
        nueva.setRucCedula("3-101-123456");
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(3L));
        when(empresaRepo.findByIdForUpdate(3L)).thenReturn(Optional.of(nueva));
        when(subRepo.findActivaByEmpresaId(3L)).thenReturn(Optional.empty());
        when(repo.identificacionesDeUsuarios(3L)).thenReturn(List.of("112340567"));
        when(repo.otrosNegociosConCedulaConBeneficio(eq(3L), any(), any())).thenReturn(1L);
        when(repo.marcarInicioCobro(any(), any(), any())).thenReturn(1);
        assertEquals(1, servicio.procesar().iniciados());
        verify(repo).marcarInicioCobro(3L, hoy, null);
    }

    @Test
    void sinCedulaOSinCoincidenciaSiRecibeElBeneficio() {
        config(true, false);
        Empresa nueva = emprendedor(3L, hoy.minusDays(2));
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(3L));
        when(empresaRepo.findByIdForUpdate(3L)).thenReturn(Optional.of(nueva));
        when(repo.identificacionesDeUsuarios(3L)).thenReturn(List.of());
        assertEquals(0, servicio.procesar().iniciados()); // sin cédula no hay vínculo: sigue su mes de gracia
        nueva.setRucCedula("3-101-123456");
        when(repo.otrosNegociosConCedulaConBeneficio(eq(3L), any(), any())).thenReturn(0L);
        when(repo.otrosPropietariosConBeneficio(eq(3L), any(), any())).thenReturn(0L);
        assertEquals(0, servicio.procesar().iniciados());
        verify(repo, never()).marcarInicioCobro(any(), any(), any());
    }

    @Test
    void antiguoSeProgramaAlEncenderConFechaFuturaYAvisoPrevio() {
        // primera corrida con el interruptor encendido: la config aún no tiene fecha de encendido
        when(lector.leer()).thenReturn(new SuscripcionEmprendedorConfig(true, 5000, 30, 10, false, 30, null));
        Empresa antigua = emprendedor(4L, hoy.minusDays(400));
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(4L));
        when(empresaRepo.findByIdForUpdate(4L)).thenReturn(Optional.of(antigua));
        when(subRepo.findActivaByEmpresaId(4L)).thenReturn(Optional.empty());
        when(repo.marcarInicioCobro(any(), any(), any())).thenReturn(1);
        assertEquals(1, servicio.procesar().iniciados());
        verify(lector).marcarEncendido(hoy);
        verify(repo).marcarInicioCobro(4L, hoy.plusDays(30), hoy.plusDays(39)); // cobra +30 días; 10 gratis desde ahí
        // el aviso ya muestra la fecha futura y que aún no cobra
        antigua.setSuscripcionEmprendedorCobroDesde(hoy.plusDays(30));
        antigua.setSuscripcionEmprendedorGratisHasta(hoy.plusDays(39));
        when(lector.leer()).thenReturn(new SuscripcionEmprendedorConfig(true, 5000, 30, 10, false, 30, hoy));
        when(empresaRepo.findById(4L)).thenReturn(Optional.of(antigua));
        Map<String, Object> a = servicio.aviso(4L);
        assertEquals(hoy.plusDays(30), a.get("cobroDesde"));
        assertEquals(false, a.get("yaCobra"));
        assertEquals(10, a.get("diasGratisRestantes"));
    }

    @Test
    void alApagarseSeBorraLaFechaDeEncendido() {
        when(lector.leer()).thenReturn(new SuscripcionEmprendedorConfig(false, 5000, 30, 10, false, 30, hoy.minusDays(3)));
        servicio.procesar();
        verify(lector).limpiarEncendido();
        verifyNoInteractions(repo);
    }

    @Test
    void sinGratisSiYaUsoSuPrimerMes() {
        config(true, false);
        Empresa e = emprendedor(1L, hoy.minusDays(30));
        e.setPrimerMesGratisUsadoEn(hoy.minusDays(5).atStartOfDay());
        when(repo.idsSinCobroIniciado()).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        when(subRepo.findActivaByEmpresaId(1L)).thenReturn(Optional.empty());
        when(repo.marcarInicioCobro(any(), any(), any())).thenReturn(1);
        servicio.procesar();
        verify(repo).marcarInicioCobro(1L, hoy, null);
    }

    @Test
    void exigirPagoSoloConSegundoInterruptorYGratisTerminado() {
        Empresa e = emprendedor(1L, hoy.minusDays(60));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(20));
        e.setSuscripcionEmprendedorGratisHasta(hoy.minusDays(11));
        when(repo.idsSinCobroIniciado()).thenReturn(List.of());
        when(repo.idsConCobroIniciado(hoy)).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        when(subRepo.findActivaByEmpresaId(1L)).thenReturn(Optional.empty());

        config(true, false);
        assertEquals(0, servicio.procesar().exigidos());
        assertEquals("ACTIVO", e.getEstadoPlan());

        config(true, true);
        assertEquals(1, servicio.procesar().exigidos());
        assertEquals("REQUIERE_MEMBRESIA", e.getEstadoPlan());
    }

    @Test
    void exigirPagoNoTocaAQuienSigueEnSusDiasGratis() {
        config(true, true);
        Empresa e = emprendedor(1L, hoy.minusDays(60));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(3));
        e.setSuscripcionEmprendedorGratisHasta(hoy.plusDays(6));
        when(repo.idsSinCobroIniciado()).thenReturn(List.of());
        when(repo.idsConCobroIniciado(hoy)).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        assertEquals(0, servicio.procesar().exigidos());
        assertEquals("ACTIVO", e.getEstadoPlan());
    }

    @Test
    void avisoSoloSiElJobYaEscribioCobroDesde() {
        config(true, false);
        Empresa e = emprendedor(1L, hoy.minusDays(90)); // ya cumplió el mes, pero el job aún no marcó nada
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(e));
        assertNull(servicio.aviso(1L));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(1));
        Map<String, Object> a = servicio.aviso(1L);
        assertNotNull(a);
        assertEquals(5000, a.get("montoCrc"));
        assertEquals("CRC", a.get("moneda"));
        assertFalse(a.containsKey("diasGratisRestantes")); // sin días gratis no se habla de «gratis»
    }

    @Test
    void avisoNoSeMuestraAQuienYaPaga() {
        config(true, false);
        Empresa e = emprendedor(1L, hoy.minusDays(90));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(1));
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(e));
        when(subRepo.findActivaByEmpresaId(1L)).thenReturn(Optional.of(new Suscripcion()));
        assertNull(servicio.aviso(1L));
    }

    @Test
    void exigirPagoDejaUnDiaDeMargenParaElWebhook() {
        config(true, true);
        Empresa e = emprendedor(1L, hoy.minusDays(60));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(11));
        e.setSuscripcionEmprendedorGratisHasta(hoy.minusDays(1)); // el último día gratis fue ayer
        when(repo.idsSinCobroIniciado()).thenReturn(List.of());
        when(repo.idsConCobroIniciado(hoy)).thenReturn(List.of(1L));
        when(empresaRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(e));
        assertEquals(0, servicio.procesar().exigidos());
        assertEquals("ACTIVO", e.getEstadoPlan());
        e.setSuscripcionEmprendedorGratisHasta(hoy.minusDays(2));
        assertEquals(1, servicio.procesar().exigidos());
    }

    @Test
    void avisoNoSeMuestraSiElMontoPublicadoNoCoincide() {
        when(lector.leer()).thenReturn(new SuscripcionEmprendedorConfig(true, 5000, 30, 10, false));
        servicio = new SuscripcionEmprendedorService(lector, repo, empresaRepo, subRepo,
            new SuscripcionEmprendedorCobroTx(repo, empresaRepo, subRepo),
            new PreciosPlanesConfig("9", "12900", "28900", "usd"), Clock.fixed(Instant.parse("2026-03-15T18:00:00Z"), CR));
        Empresa e = emprendedor(1L, hoy.minusDays(90));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(1));
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(e));
        assertNull(servicio.aviso(1L));
    }

    @Test
    void avisoMuestraGratisRestantesYAltaUsaEsaVentana() {
        config(true, false);
        Empresa e = emprendedor(1L, hoy.minusDays(40));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(2));
        e.setSuscripcionEmprendedorGratisHasta(hoy.plusDays(7));
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(e));
        assertEquals(7, servicio.aviso(1L).get("diasGratisRestantes"));
        assertEquals(7, servicio.diasGratisParaAlta(e));
    }

    @Test
    void negocioDeOtroPlanOSuspendidoNoVeAviso() {
        config(true, false);
        Empresa e = emprendedor(1L, hoy.minusDays(90));
        e.setSuscripcionEmprendedorCobroDesde(hoy.minusDays(1));
        e.setPlanSaas("PYME");
        when(empresaRepo.findById(1L)).thenReturn(Optional.of(e));
        assertNull(servicio.aviso(1L));
    }
}
