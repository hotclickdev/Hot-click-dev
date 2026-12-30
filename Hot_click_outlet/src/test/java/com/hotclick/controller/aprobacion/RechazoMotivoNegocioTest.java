package com.hotclick.controller.aprobacion;

import com.hotclick.controller.EmpresaPerfilController;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.SancionPlataformaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.CupoEmprendedorAprobacionService;
import com.hotclick.service.EmpresaAprobacionService;
import com.hotclick.service.EmpresaPerfilService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.TelegramNotificacionClienteService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** H-103: el motivo del rechazo se guarda y solo lo ve el dueño del negocio rechazado. */
class RechazoMotivoNegocioTest {

    // ---------- Handler ----------

    @Test
    void handlerPasaElMotivoAlServicio() {
        SolicitudAdminGuard guard = mock(SolicitudAdminGuard.class);
        EmpresaAprobacionService aprob = mock(EmpresaAprobacionService.class);
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        Empresa e = empresa(7L, "RECHAZADO");
        when(aprob.rechazar(7L, "Faltan fotos del local")).thenReturn(e);
        when(usuarios.findByEmpresaIdConRoles(7L)).thenReturn(List.of());
        SolicitudEmpresaHandler h = new SolicitudEmpresaHandler(null, usuarios,
            mock(NotificacionEmailService.class), aprob, guard, mock(TelegramNotificacionClienteService.class));

        var r = h.rechazar(7L, Map.of("comentario", "Faltan fotos del local"));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(aprob).rechazar(7L, "Faltan fotos del local");
    }

    @Test
    void sinAdminNoSeRechazaNiSeGuardaNada() {
        SolicitudAdminGuard guard = mock(SolicitudAdminGuard.class);
        when(guard.denyIfNotAdmin()).thenReturn(ResponseEntity.status(403).body(ResponseDTO.error("no")));
        EmpresaAprobacionService aprob = mock(EmpresaAprobacionService.class);
        SolicitudEmpresaHandler h = new SolicitudEmpresaHandler(null, null, null, aprob, guard, null);

        assertThat(h.rechazar(7L, Map.of("comentario", "x")).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(aprob);
    }

    // ---------- Servicio ----------

    @Test
    void servicioGuardaMotivoYFecha() {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        Empresa e = empresa(7L, "PENDIENTE_APROBACION");
        when(repo.findByIdForUpdate(7L)).thenReturn(Optional.of(e));
        when(repo.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));
        EmpresaAprobacionService s = new EmpresaAprobacionService();
        ReflectionTestUtils.setField(s, "empresaRepository", repo);
        ReflectionTestUtils.setField(s, "cupoEmprendedorAprobacionService", mock(CupoEmprendedorAprobacionService.class));

        Empresa out = s.rechazar(7L, "  Faltan fotos del local  ");

        assertThat(out.getEstadoEmpresa()).isEqualTo("RECHAZADO");
        assertThat(out.getMotivoRechazo()).isEqualTo("Faltan fotos del local");
        assertThat(out.getFechaRechazo()).isNotNull();
    }

    @Test
    void motivoVacioQuedaNuloYLargoSeRecorta() {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        when(repo.findByIdForUpdate(7L)).thenReturn(Optional.of(empresa(7L, "PENDIENTE_APROBACION")));
        when(repo.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));
        EmpresaAprobacionService s = new EmpresaAprobacionService();
        ReflectionTestUtils.setField(s, "empresaRepository", repo);
        ReflectionTestUtils.setField(s, "cupoEmprendedorAprobacionService", mock(CupoEmprendedorAprobacionService.class));

        assertThat(s.rechazar(7L, "   ").getMotivoRechazo()).isNull();
        assertThat(s.rechazar(7L, "x".repeat(900)).getMotivoRechazo()).hasSize(500);
    }

    // ---------- Endpoint del panel (/api/empresa/perfil) ----------

    @Test
    @SuppressWarnings("unchecked")
    void elDuenoVeElMotivoDeSuNegocio() {
        Map<String, Object> data = (Map<String, Object>) perfil(7L, true, true).getBody().getData();
        assertThat(data).containsEntry("estadoEmpresa", "RECHAZADO")
            .containsEntry("motivoRechazo", "Faltan fotos del local")
            .containsKey("fechaRechazo");
    }

    @Test
    @SuppressWarnings("unchecked")
    void soporteImpersonandoVeElMotivoDeSuNegocio() {
        Map<String, Object> data = (Map<String, Object>) perfil(7L, false, true).getBody().getData();
        assertThat(data).containsEntry("estadoEmpresa", "RECHAZADO")
            .containsEntry("motivoRechazo", "Faltan fotos del local")
            .containsKey("fechaRechazo");
    }

    @Test
    @SuppressWarnings("unchecked")
    void unEmpleadoDelNegocioNoVeElMotivo() {
        Map<String, Object> data = (Map<String, Object>) perfil(7L, false, false).getBody().getData();
        assertThat(data).doesNotContainKeys("motivoRechazo", "fechaRechazo");
    }

    @Test
    @SuppressWarnings("unchecked")
    void otroNegocioNoRecibeElMotivoAjeno() {
        // La sesión es del negocio 8 (aprobado): nunca se lee el 7, y el 8 no trae campos de rechazo.
        Map<String, Object> data = (Map<String, Object>) perfil(8L, true, true).getBody().getData();
        assertThat(data).containsEntry("id", 8L).doesNotContainKeys("motivoRechazo", "fechaRechazo");
        verify(ultimoRepo, never()).findById(7L);
    }

    private EmpresaRepository ultimoRepo;

    private ResponseEntity<ResponseDTO> perfil(Long empresaSesion, boolean puedeGestionar, boolean puedeLeerDatosDueno) {
        Empresa rechazada = empresa(7L, "RECHAZADO");
        rechazada.setMotivoRechazo("Faltan fotos del local");
        rechazada.setFechaRechazo(java.time.LocalDateTime.of(2026, 12, 10, 9, 0));
        Empresa otra = empresa(8L, "ACTIVO");
        ultimoRepo = mock(EmpresaRepository.class);
        when(ultimoRepo.findById(7L)).thenReturn(Optional.of(rechazada));
        when(ultimoRepo.findById(8L)).thenReturn(Optional.of(otra));
        SancionPlataformaRepository sanciones = mock(SancionPlataformaRepository.class);
        when(sanciones.findFirstByEmpresaIdAndActivaTrueOrderByCreadaDesc(anyLong())).thenReturn(Optional.empty());
        EmpresaPerfilService service = new EmpresaPerfilService();
        ReflectionTestUtils.setField(service, "empresaRepository", ultimoRepo);
        ReflectionTestUtils.setField(service, "sancionRepo", sanciones);

        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(empresaSesion);
        when(scope.isImpersonating()).thenReturn(!puedeGestionar && puedeLeerDatosDueno);
        PropietarioGuard guard = mock(PropietarioGuard.class);
        when(guard.puedeGestionarEmpresa(empresaSesion)).thenReturn(puedeGestionar);
        when(guard.puedeLeerDatosDueno(empresaSesion)).thenReturn(puedeLeerDatosDueno);

        EmpresaPerfilController c = new EmpresaPerfilController();
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "empresaPerfilService", service);
        ReflectionTestUtils.setField(c, "propietarioGuard", guard);
        return c.get();
    }

    private static Empresa empresa(Long id, String estado) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setNombreEmpresa("Negocio " + id);
        e.setEstadoEmpresa(estado);
        return e;
    }
}
