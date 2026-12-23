package com.hotclick.controller;

import com.hotclick.controller.aprobacion.SolicitudAdminGuard;
import com.hotclick.controller.aprobacion.SolicitudEmpresaHandler;
import com.hotclick.model.Empresa;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.EmpresaAprobacionService;
import com.hotclick.service.FeatureFlagService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.reembolso.ReembolsoOnvoService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** F3a-003: reembolso ONVO, aprobar/rechazar negocio y flags dejan fila de auditoría. */
class AdminAccionesAuditadasTest {

    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);

    @Test
    void reembolsoOnvoAudita() {
        ReembolsoOnvoService svc = mock(ReembolsoOnvoService.class);
        when(svc.reembolsar(7L)).thenReturn(new ReembolsoOnvoService.Resultado(200, "ok", "CANCELADO", "REEMBOLSADO"));
        AdminReembolsoOnvoController c = new AdminReembolsoOnvoController(svc, null, null);
        ReflectionTestUtils.setField(c, "auditoria", auditoria);

        c.reembolsar(7L);

        verify(auditoria).registrarAccionAdmin(eq("REEMBOLSO_ONVO"), eq("PEDIDO"), eq(7L), isNull(), contains("REEMBOLSADO"));
    }

    @Test
    void reembolsoRechazadoPorOnvoNoAudita() {
        ReembolsoOnvoService svc = mock(ReembolsoOnvoService.class);
        when(svc.reembolsar(7L)).thenReturn(new ReembolsoOnvoService.Resultado(502, "no", "PAGADO", "CAPTURADO"));
        AdminReembolsoOnvoController c = new AdminReembolsoOnvoController(svc, null, null);
        ReflectionTestUtils.setField(c, "auditoria", auditoria);
        c.reembolsar(7L);
        org.mockito.Mockito.verifyNoInteractions(auditoria);
    }

    @Test
    void flagsAuditan() {
        FeatureFlagController c = new FeatureFlagController(mock(FeatureFlagService.class));
        ReflectionTestUtils.setField(c, "auditoria", auditoria);
        c.activar(3L, "mi_flag", null);
        c.desactivar(3L, "mi_flag");
        verify(auditoria).registrarAccionAdmin(eq("FLAG_ACTIVADO"), eq("FLAG"), isNull(), eq(3L), eq("mi_flag"));
        verify(auditoria).registrarAccionAdmin(eq("FLAG_DESACTIVADO"), eq("FLAG"), isNull(), eq(3L), eq("mi_flag"));
    }
}
