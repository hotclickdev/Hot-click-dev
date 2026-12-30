package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.EquipoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** R-019: GET /api/empresa/equipo/invitaciones es solo del propietario y usa la empresa de la sesión. */
@DisplayName("EquipoController.invitacionesPendientes")
class EquipoControllerInvitacionesPendientesTest {

    private static final long EMPRESA = 7L;

    private final CompanyScope scope = mock(CompanyScope.class);
    private final PropietarioGuard guard = mock(PropietarioGuard.class);
    private final EquipoService servicio = mock(EquipoService.class);
    private final EquipoController controller = new EquipoController();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "equipoService", servicio);
        ReflectionTestUtils.setField(controller, "propietarioGuard", guard);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(EMPRESA);
    }

    @Test
    @DisplayName("el propietario recibe la lista de su empresa")
    void propietarioLista() {
        when(scope.isEmprendedor()).thenReturn(true);
        when(guard.puedeEditarNegocio(EMPRESA)).thenReturn(true);
        List<Map<String, Object>> filas = List.of(Map.of("correo", "ana@ejemplo.cr"));
        when(servicio.listarInvitacionesPendientes(EMPRESA)).thenReturn(filas);

        ResponseEntity<?> r = controller.invitacionesPendientes();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(servicio).listarInvitacionesPendientes(EMPRESA);
    }

    @Test
    @DisplayName("un miembro del equipo (no propietario) recibe 403 y no se consulta nada")
    void miembroDenegado() {
        when(scope.isEmprendedor()).thenReturn(true);
        when(guard.puedeEditarNegocio(EMPRESA)).thenReturn(false);

        ResponseEntity<?> r = controller.invitacionesPendientes();

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        verify(servicio, never()).listarInvitacionesPendientes(EMPRESA);
    }

    @Test
    @DisplayName("una sesión de soporte en solo lectura recibe 403; con escritura en ese negocio, la lista")
    void soporteSoloConEscritura() {
        ReflectionTestUtils.setField(controller, "propietarioGuard", new PropietarioGuard(scope, null));
        when(scope.isEmprendedor()).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(true);
        when(scope.getCurrentEmpresaId()).thenReturn(EMPRESA);

        assertThat(controller.invitacionesPendientes().getStatusCode().value()).isEqualTo(403);
        verify(servicio, never()).listarInvitacionesPendientes(EMPRESA);

        when(scope.isImpersonationWriteMode()).thenReturn(true);
        assertThat(controller.invitacionesPendientes().getStatusCode().value()).isEqualTo(200);
        when(scope.getCurrentEmpresaId()).thenReturn(EMPRESA + 1);
        assertThat(controller.invitacionesPendientes().getStatusCode().value()).as("otro negocio").isEqualTo(403);
    }
}
