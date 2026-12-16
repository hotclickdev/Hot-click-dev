package com.hotclick.service.fiscal.facturanegocio;

import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.FacturaNegocio;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.FacturaNegocioRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.contador.ContadorAvisosService;
import com.hotclick.service.email.NotificacionNegocioEmailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DisplayName("Recordatorios de la factura a HotClick: envío, idempotencia y resumen trimestral")
class FacturaNegocioRecordatorioServiceTest {

    static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 16, 9, 0, 0, 123_456_789);
    static final LocalDateTime AHORA_MS = LocalDateTime.of(2026, 12, 16, 9, 0, 0, 123_000_000);

    private FacturaNegocioRepository repo;
    private EmpresaRepository empresas;
    private UsuarioRepository usuarios;
    private NotificacionNegocioEmailSender correo;
    private TelegramNotificacionClienteService telegram;
    private ContadorAvisosService avisos;
    private CompanyScope scope;
    private FacturaNegocioRecordatorioService svc;

    @BeforeEach
    void setUp() {
        repo = mock(FacturaNegocioRepository.class);
        empresas = mock(EmpresaRepository.class);
        usuarios = mock(UsuarioRepository.class);
        correo = mock(NotificacionNegocioEmailSender.class);
        telegram = mock(TelegramNotificacionClienteService.class);
        avisos = mock(ContadorAvisosService.class);
        scope = mock(CompanyScope.class);
        svc = new FacturaNegocioRecordatorioService(repo, empresas, usuarios, correo, telegram, avisos, scope);
    }

    private static FacturaNegocio factura(long id, long empresaId, String estado, int recordatorios, LocalDateTime ultimo) {
        FacturaNegocio f = new FacturaNegocio();
        ReflectionTestUtils.setField(f, "id", id);
        f.setEmpresaId(empresaId);
        f.setEstado(estado);
        f.setPeriodoDesde(LocalDate.of(2026, 11, 16));
        f.setPeriodoHasta(LocalDate.of(2026, 11, 30));
        f.setFechaLimite(LocalDate.of(2026, 12, 7));
        f.setMontoCrc(113_000);
        f.setRecordatorios(recordatorios);
        f.setUltimoRecordatorio(ultimo);
        return f;
    }

    private static Empresa negocio(long id, boolean inscritoVerificado) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setNombreComercial("Negocio " + id);
        e.setSituacionFiscal(inscritoVerificado ? "INSCRITO" : "NO_INSCRITO");
        e.setFiscalVerificado(inscritoVerificado);
        e.setCorreoEmpresa("negocio" + id + "@ejemplo.test");
        return e;
    }

    private static List<Object[]> contacto(long empresaId, String correo) {
        List<Object[]> filas = new ArrayList<>();
        filas.add(new Object[] {empresaId, correo, "Dueña"});
        return filas;
    }

    @Test
    @DisplayName("Pasó el plazo sin factura: reserva, manda correo + Telegram y deja aviso al ADMIN")
    void recuerdaVencida() {
        FacturaNegocio f = factura(10L, 5L, FacturaNegocio.VENCIDA, 0, null);
        when(repo.candidatasRecordatorio(any(), anyInt(), any(), any())).thenReturn(List.of(f));
        when(empresas.findAllById(any())).thenReturn(List.of(negocio(5L, true)));
        when(repo.idsReservados(anyCollection(), eq(AHORA_MS))).thenReturn(List.of(10L));
        when(usuarios.contactosEmprendedor(anyCollection())).thenReturn(contacto(5L, "duena@ejemplo.test"));

        assertThat(svc.recordarVencidas(AHORA)).isEqualTo(1);

        verify(repo).reservarRecordatorio(eq(List.of(10L)), eq(AHORA_MS), eq(AHORA.toLocalDate()),
            eq(FacturaNegocioRecordatorioCalculo.MAX_RECORDATORIOS), eq(AHORA_MS.minusDays(7)));
        verify(correo).enviarRecordatorioFacturaHotclick(eq("duena@ejemplo.test"), eq("Dueña"), anyString(),
            eq("2026-12-07"), eq(113_000), eq(1), eq(FacturaNegocioRecordatorioCalculo.MAX_RECORDATORIOS));
        verify(telegram).notificarRecordatorioFacturaHotclick(5L, 0L);
        verify(avisos).registrar(eq("FACTURAS_PENDIENTES:2026-12-14"), eq("FACTURAS_PENDIENTES"), anyString(),
            anyString(), eq(AHORA.toLocalDate()));
    }

    @Test
    @DisplayName("Idempotencia: si otra corrida ya la reservó, esta no envía nada")
    void noDuplicaSiOtraCorridaLaReservo() {
        FacturaNegocio f = factura(10L, 5L, FacturaNegocio.VENCIDA, 0, null);
        when(repo.candidatasRecordatorio(any(), anyInt(), any(), any())).thenReturn(List.of(f));
        when(empresas.findAllById(any())).thenReturn(List.of(negocio(5L, true)));
        when(repo.idsReservados(anyCollection(), any())).thenReturn(List.of());
        when(usuarios.contactosEmprendedor(anyCollection())).thenReturn(contacto(5L, "duena@ejemplo.test"));

        assertThat(svc.recordarVencidas(AHORA)).isZero();
        verifyNoInteractions(correo, telegram, avisos);
    }

    @Test
    @DisplayName("Idempotencia: segunda corrida dentro del intervalo no encuentra candidatas y no reserva")
    void segundaCorridaDelDia() {
        when(repo.candidatasRecordatorio(any(), anyInt(), any(), any())).thenReturn(List.of());
        assertThat(svc.recordarVencidas(AHORA.plusHours(2))).isZero();
        verify(repo, never()).reservarRecordatorio(anyCollection(), any(), any(), anyInt(), any());
        verifyNoInteractions(correo, telegram, avisos);
    }

    @Test
    @DisplayName("Una candidata con recordatorio reciente (dentro del intervalo) se descarta antes de reservar")
    void descartaDentroDelIntervalo() {
        FacturaNegocio reciente = factura(11L, 5L, FacturaNegocio.VENCIDA, 1, AHORA.minusDays(2));
        when(repo.candidatasRecordatorio(any(), anyInt(), any(), any())).thenReturn(List.of(reciente));
        when(empresas.findAllById(any())).thenReturn(List.of(negocio(5L, true)));
        assertThat(svc.recordarVencidas(AHORA)).isZero();
        verify(repo, never()).reservarRecordatorio(anyCollection(), any(), any(), anyInt(), any());
        verifyNoInteractions(correo, telegram);
    }

    @Test
    @DisplayName("Negocio que ya no está inscrito y verificado: no se le recuerda")
    void noInscritoNoRecibe() {
        FacturaNegocio f = factura(12L, 6L, FacturaNegocio.VENCIDA, 0, null);
        when(repo.candidatasRecordatorio(any(), anyInt(), any(), any())).thenReturn(List.of(f));
        when(empresas.findAllById(any())).thenReturn(List.of(negocio(6L, false)));
        assertThat(svc.recordarVencidas(AHORA)).isZero();
        verify(repo, never()).reservarRecordatorio(anyCollection(), any(), any(), anyInt(), any());
        verifyNoInteractions(correo, telegram);
    }

    @Test
    @DisplayName("Sin emprendedor con correo: usa el correo del negocio")
    void usaCorreoDelNegocio() {
        FacturaNegocio f = factura(13L, 7L, FacturaNegocio.RECHAZADA, 2, AHORA.minusDays(8));
        when(repo.candidatasRecordatorio(any(), anyInt(), any(), any())).thenReturn(List.of(f));
        when(empresas.findAllById(any())).thenReturn(List.of(negocio(7L, true)));
        when(repo.idsReservados(anyCollection(), any())).thenReturn(List.of(13L));
        when(usuarios.contactosEmprendedor(anyCollection())).thenReturn(List.of());
        assertThat(svc.recordarVencidas(AHORA)).isEqualTo(1);
        verify(correo).enviarRecordatorioFacturaHotclick(eq("negocio7@ejemplo.test"), eq("Negocio 7"), anyString(),
            anyString(), anyInt(), eq(3), anyInt());
    }

    @Test
    @DisplayName("Resumen trimestral: fuera de la ventana no consulta; dentro avisa una vez con faltantes e IVA")
    void resumenTrimestral() {
        assertThat(svc.avisarCierreTrimestral(LocalDate.of(2026, 12, 16))).isFalse();
        verifyNoInteractions(repo, avisos);

        List<Object[]> totales = new ArrayList<>();
        totales.add(new Object[] {3L, 2L, 226_000L});
        when(repo.totalesAdeudados(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31))).thenReturn(totales);
        when(avisos.registrar(anyString(), anyString(), anyString(), anyString(), any())).thenReturn(true);
        assertThat(svc.avisarCierreTrimestral(LocalDate.of(2026, 12, 22))).isTrue();
        verify(avisos).registrar(eq("FACTURAS_TRIMESTRE:2026-10-01"), eq("FACTURAS_TRIMESTRE"),
            eq("Cierre del trimestre: 3 factura(s) de negocios sin subir"),
            org.mockito.ArgumentMatchers.contains("26"), eq(LocalDate.of(2026, 12, 31)));
    }

    @Test
    @DisplayName("Resumen trimestral sin faltantes: no deja aviso")
    void trimestreSinFaltantes() {
        List<Object[]> totales = new ArrayList<>();
        totales.add(new Object[] {0L, 0L, 0L});
        when(repo.totalesAdeudados(any(), any())).thenReturn(totales);
        assertThat(svc.avisarCierreTrimestral(LocalDate.of(2026, 12, 30))).isFalse();
        verifyNoInteractions(avisos);
    }

    @Test
    @DisplayName("Facturas pendientes: solo ADMIN sin impersonar; agrupa por negocio con IVA estimado")
    void pendientesAdmin() {
        assertThatThrownBy(() -> svc.pendientes()).isInstanceOf(TenantAccessDeniedException.class);
        when(scope.isAdminIT()).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(true);
        assertThatThrownBy(() -> svc.pendientes()).isInstanceOf(TenantAccessDeniedException.class);
        verifyNoInteractions(repo);

        when(scope.isImpersonating()).thenReturn(false);
        List<Object[]> filas = new ArrayList<>();
        filas.add(new Object[] {5L, 2L, 113_000L, 1L, LocalDate.of(2026, 12, 7), 2});
        when(repo.pendientesPorNegocio(any(), any())).thenReturn(filas);
        when(repo.totalesAdeudados(any(), any())).thenReturn(List.of());
        when(empresas.findAllById(any())).thenReturn(List.of(negocio(5L, true)));
        var m = svc.pendientes();
        @SuppressWarnings("unchecked")
        var negocios = (List<java.util.Map<String, Object>>) m.get("negocios");
        assertThat(negocios).hasSize(1);
        assertThat(negocios.get(0)).containsEntry("nombreNegocio", "Negocio 5").containsEntry("facturas", 2L)
            .containsEntry("vencidas", 1L).containsEntry("ivaEstimadoCrc", 13_000L).containsEntry("recordatorios", 2L);
        @SuppressWarnings("unchecked")
        var trimestre = (java.util.Map<String, Object>) m.get("trimestre");
        assertThat(trimestre).containsEntry("facturasFaltantes", 0L);
    }

    @Test
    @DisplayName("Job: corre los dos pasos con el reloj de Costa Rica y un fallo no frena el otro")
    void job() {
        FacturaNegocioRecordatorioService s = mock(FacturaNegocioRecordatorioService.class);
        when(s.recordarVencidas(any())).thenThrow(new IllegalStateException("caída"));
        Clock reloj = Clock.fixed(LocalDateTime.of(2026, 12, 22, 15, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        new FacturaNegocioRecordatorioJob(s, reloj).ejecutar();
        verify(s).recordarVencidas(LocalDateTime.of(2026, 12, 22, 15, 0));
        verify(s).avisarCierreTrimestral(LocalDate.of(2026, 12, 22));
        verify(s, never()).pendientes();
        verifyNoMoreInteractions(s);
    }
}
