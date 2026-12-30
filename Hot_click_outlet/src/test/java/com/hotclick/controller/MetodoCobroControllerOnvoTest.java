package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.MetodoCobroCambioService;
import com.hotclick.service.MetodoCobroService;
import com.hotclick.service.onvo.cuenta.CuentaOnvoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@DisplayName("Registro del negocio en ONVO — solo el propietario ve el enlace")
class MetodoCobroControllerOnvoTest {

    private static final Long EMPRESA = 7L;
    private static final String ENLACE = "https://onvopay.com/setup/x";

    private CompanyScope scope;
    private PropietarioGuard guard;
    private CuentaOnvoService cuentas;
    private MetodoCobroController controller;

    @BeforeEach
    void setUp() {
        scope = mock(CompanyScope.class);
        guard = mock(PropietarioGuard.class);
        cuentas = mock(CuentaOnvoService.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(EMPRESA);
        controller = new MetodoCobroController(mock(MetodoCobroService.class),
            mock(MetodoCobroCambioService.class), scope, guard, cuentas);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> datos(ResponseEntity<ResponseDTO> r) {
        return (Map<String, Object>) r.getBody().getData();
    }

    @Test
    @DisplayName("El propietario con su propia sesión ve el estado y el enlace")
    void propietarioVeEnlace() {
        when(guard.puedeGestionarEmpresa(EMPRESA)).thenReturn(true);
        when(guard.esPropietarioSinSoporte(EMPRESA)).thenReturn(true);
        when(cuentas.estadoParaPropietario(EMPRESA, false)).thenReturn(Map.of("estado", "PENDIENTE_ONBOARDING", "enlace", ENLACE));

        var r = controller.estadoOnvo();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(datos(r)).containsEntry("estado", "PENDIENTE_ONBOARDING").containsEntry("enlace", ENLACE)
            .containsEntry("puedeCompletar", true);
    }

    @Test
    @DisplayName("Sesión de soporte del administrador: ve el estado pero nunca el enlace")
    void soporteNoVeEnlace() {
        when(guard.puedeGestionarEmpresa(EMPRESA)).thenReturn(true);
        when(guard.esPropietarioSinSoporte(EMPRESA)).thenReturn(false);
        when(cuentas.estadoParaPropietario(EMPRESA, false)).thenReturn(Map.of("estado", "PENDIENTE_ONBOARDING", "enlace", ENLACE));

        var r = controller.estadoOnvo();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(datos(r)).containsEntry("estado", "PENDIENTE_ONBOARDING").containsEntry("enlace", null)
            .containsEntry("puedeCompletar", false);
    }

    @Test
    @DisplayName("Quien no gestiona el negocio (equipo, otro rol) recibe 403 y no se consulta ONVO")
    void sinPermisoNoLee() {
        when(guard.puedeGestionarEmpresa(EMPRESA)).thenReturn(false);

        assertThat(controller.estadoOnvo().getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(cuentas);
    }

    @Test
    @DisplayName("Pedir el enlace exige ser propietario sin soporte: si no, 403 y no se crea nada en ONVO")
    void pedirEnlaceSoloPropietario() {
        doThrow(new AccessDeniedException(PropietarioGuard.MSG)).when(guard).exigirPropietario(EMPRESA);

        assertThatThrownBy(() -> controller.enlaceOnvo()).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(cuentas);
    }

    @Test
    @DisplayName("El propietario pide el enlace y la cuenta se crea o renueva en ONVO")
    void propietarioPideEnlace() {
        when(cuentas.estadoParaPropietario(EMPRESA, true)).thenReturn(Map.of("estado", "PENDIENTE_ONBOARDING", "enlace", ENLACE));

        var r = controller.enlaceOnvo();

        verify(guard).exigirPropietario(EMPRESA);
        assertThat(datos(r)).containsEntry("enlace", ENLACE);
    }
}
