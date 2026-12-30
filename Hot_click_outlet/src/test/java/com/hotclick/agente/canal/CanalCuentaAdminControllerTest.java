package com.hotclick.agente.canal;

import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.TenantService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class CanalCuentaAdminControllerTest {

    @Test
    void quienNoEsDuenoNoPuedeDesconectar() {
        CanalCuentaService service = mock(CanalCuentaService.class);
        CompanyScope scope = mock(CompanyScope.class);
        TenantService tenant = mock(TenantService.class);
        PropietarioGuard guard = mock(PropietarioGuard.class);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(tenant.tieneFeature("ai")).thenReturn(true);
        doThrow(new TenantAccessDeniedException("solo el dueño")).when(guard).exigirGestionEmpresa(7L);
        CanalCuentaAdminController controller = new CanalCuentaAdminController(service, scope, tenant, guard);

        assertThatThrownBy(() -> controller.desconectar(1L)).isInstanceOf(TenantAccessDeniedException.class);
        verifyNoInteractions(service);
    }
}
