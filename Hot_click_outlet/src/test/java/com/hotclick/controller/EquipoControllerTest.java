package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.EquipoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El teléfono de la invitación nunca llega null/vacio al service y nunca supera 20 caracteres (columna usuario.telefono). */
@DisplayName("EquipoController.invitar: normalización del teléfono")
class EquipoControllerTest {

    private static final long EMPRESA = 7L;
    private static final long USUARIO = 3L;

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
        when(scope.getCurrentUserId()).thenReturn(USUARIO);
        when(scope.isEmprendedor()).thenReturn(true);
        when(guard.puedeEditarNegocio(EMPRESA)).thenReturn(true);
        when(guard.puedeGestionarEmpresa(EMPRESA)).thenReturn(true);
    }

    @Test
    @DisplayName("telefono null se guarda como 00000000")
    void telefonoNull() {
        Map<String, String> body = new java.util.HashMap<>();
        body.put("nombre", "Ana");
        body.put("correo", "ana@test.cr");
        ResponseEntity<?> r = controller.invitar(body);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(servicio).invitar(eq(EMPRESA), eq("Ana"), eq("ana@test.cr"), eq("00000000"), eq("EDITOR"), eq(USUARIO));
    }

    @Test
    @DisplayName("telefono en blanco se guarda como 00000000")
    void telefonoBlanco() {
        ResponseEntity<?> r = controller.invitar(Map.of(
            "nombre", "Ana", "correo", "ana@test.cr", "telefono", "   "));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(servicio).invitar(eq(EMPRESA), eq("Ana"), eq("ana@test.cr"), eq("00000000"), eq("EDITOR"), eq(USUARIO));
    }

    @Test
    @DisplayName("telefono con espacios se recorta")
    void telefonoSeRecorta() {
        ResponseEntity<?> r = controller.invitar(Map.of(
            "nombre", "Ana", "correo", "ana@test.cr", "telefono", " 88887777 "));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(servicio).invitar(eq(EMPRESA), eq("Ana"), eq("ana@test.cr"), eq("88887777"), eq("EDITOR"), eq(USUARIO));
    }

    @Test
    @DisplayName("telefono mayor a 20 caracteres se rechaza con 400")
    void telefonoMayorA20SeRechaza() {
        ResponseEntity<?> r = controller.invitar(Map.of(
            "nombre", "Ana", "correo", "ana@test.cr", "telefono", "8888-8888-8888-88889999"));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("invitar cajero con telefono null tambien normaliza")
    void cajeroTelefonoNull() {
        when(guard.puedeAsignarCajero(EMPRESA, null)).thenReturn(true);

        ResponseEntity<?> r = controller.invitar(Map.of(
            "nombre", "Ana", "correo", "ana@test.cr", "rolEnEmpresa", "CAJERO"));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(servicio).invitar(eq(EMPRESA), eq("Ana"), eq("ana@test.cr"), eq("00000000"), eq("CAJERO"), eq(USUARIO));
    }
}
