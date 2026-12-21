package com.hotclick.controller.aprobacion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.EmpresaAprobacionService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.TelegramNotificacionClienteService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** F3a-003: aprobar y rechazar un negocio dejan fila de auditoría. */
class NegocioAprobacionAuditoriaTest {

    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);

    @Test
    void aprobarYRechazarNegocioAuditan() {
        SolicitudAdminGuard guard = mock(SolicitudAdminGuard.class);
        EmpresaAprobacionService aprob = mock(EmpresaAprobacionService.class);
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        EmpresaRepository repo = mock(EmpresaRepository.class);
        Empresa pendiente = new Empresa();
        pendiente.setId(4L);
        pendiente.setEstadoEmpresa("PENDIENTE_APROBACION");
        Empresa aprobada = new Empresa();
        aprobada.setId(4L);
        aprobada.setEstadoEmpresa("ACTIVO");
        Empresa rechazada = new Empresa();
        rechazada.setId(4L);
        rechazada.setEstadoEmpresa("RECHAZADO");
        rechazada.setMotivoRechazo("fotos");
        when(repo.findById(4L)).thenReturn(Optional.of(pendiente));
        when(aprob.aprobarYPublicar(4L)).thenReturn(aprobada);
        when(aprob.rechazar(4L, "fotos")).thenReturn(rechazada);
        when(usuarios.findByEmpresaIdConRoles(4L)).thenReturn(List.of());
        SolicitudEmpresaHandler h = new SolicitudEmpresaHandler(repo, usuarios,
            mock(NotificacionEmailService.class), aprob, guard, mock(TelegramNotificacionClienteService.class));
        ReflectionTestUtils.setField(h, "auditoria", auditoria);

        h.aprobar(4L);
        h.rechazar(4L, Map.of("comentario", "fotos"));

        verify(auditoria).registrarAccionAdmin(eq("NEGOCIO_APROBADO"), eq("EMPRESA"), eq(4L), eq(4L),
            eq("estado PENDIENTE_APROBACION→ACTIVO"));
        verify(auditoria).registrarAccionAdmin(eq("NEGOCIO_RECHAZADO"), eq("EMPRESA"), eq(4L), eq(4L), contains("fotos"));
    }
}
