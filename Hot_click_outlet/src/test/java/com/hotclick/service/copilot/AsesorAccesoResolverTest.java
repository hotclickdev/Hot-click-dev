package com.hotclick.service.copilot;

import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Asesor: acceso por rol, sin soporte ni ADMIN de plataforma")
class AsesorAccesoResolverTest {

    private CompanyScope scope;
    private PropietarioGuard guard;
    private MiembroEmpresaRepository miembros;
    private AsesorAccesoResolver resolver;
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void setUp() {
        scope = mock(CompanyScope.class);
        guard = mock(PropietarioGuard.class);
        miembros = mock(MiembroEmpresaRepository.class);
        usuario.setId(5L);
        when(scope.getCurrentUser()).thenReturn(usuario);
        resolver = new AsesorAccesoResolver(scope, guard, miembros);
    }

    private void membresia(String rol, int estado) {
        MiembroEmpresa m = mock(MiembroEmpresa.class);
        when(m.getEstado()).thenReturn(estado);
        when(m.getRolEnEmpresa()).thenReturn(rol);
        when(miembros.findByUsuarioIdAndEmpresaId(5L, 7L)).thenReturn(Optional.of(m));
    }

    @Test
    void propietarioYMiembroActivoEntran() {
        when(guard.esPropietario(usuario, 7L)).thenReturn(true);
        assertThat(resolver.resolver(7L)).get().extracting(AsesorAcceso::rol).isEqualTo("PROPIETARIO");
        when(guard.esPropietario(usuario, 7L)).thenReturn(false);
        membresia("LECTOR", 1);
        assertThat(resolver.resolver(7L)).get().extracting(AsesorAcceso::rol).isEqualTo("LECTOR");
    }

    @Test
    void sesionDeSoporteImpersonandoNoEntra() {
        when(scope.isImpersonating()).thenReturn(true);
        when(guard.esPropietario(usuario, 7L)).thenReturn(true);
        assertThat(resolver.resolver(7L)).isEmpty();
    }

    @Test
    void adminDePlataformaNoEntraComoDueno() {
        when(scope.isAdminIT()).thenReturn(true);
        when(guard.esPropietario(usuario, 7L)).thenReturn(true);
        assertThat(resolver.resolver(7L)).isEmpty();
    }

    @Test
    void miembroInactivoRolDesconocidoOSinNegocioNoEntran() {
        membresia("EDITOR", 0);
        assertThat(resolver.resolver(7L)).isEmpty();
        membresia("FANTASMA", 1);
        assertThat(resolver.resolver(7L)).isEmpty();
        assertThat(resolver.resolver(null)).isEmpty();
        when(scope.getCurrentUser()).thenReturn(null);
        assertThat(resolver.resolver(7L)).isEmpty();
    }
}
