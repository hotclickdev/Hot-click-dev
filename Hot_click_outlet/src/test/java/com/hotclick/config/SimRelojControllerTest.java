package com.hotclick.config;

import com.hotclick.scheduler.SimAvanzarDiaService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Profiles;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("SimRelojController — candados del reloj de simulación")
class SimRelojControllerTest {

    private static final LocalDate FECHA = LocalDate.of(2027, 1, 16);

    private final SimAvanzarDiaService service = mock(SimAvanzarDiaService.class);

    private SimRelojController controller(String appUrl, String... perfiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles);
        return new SimRelojController(service, env, appUrl);
    }

    @Test
    @DisplayName("con app.url pública responde 403 y no corre ningún job")
    void urlPublicaBloquea() {
        var r = controller("https://hotclick.lat", "sim", "dev").avanzarDia(FECHA, null);
        assertThat(r.getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("con perfil prod activo responde 403 aunque la URL sea local")
    void perfilProdBloquea() {
        var r = controller("http://localhost:8081", "sim", "dev", "prod").avanzarDia(FECHA, null);
        assertThat(r.getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("en local corre el día; sin hoyDatos usa hoy en Costa Rica")
    void localCorre() {
        when(service.avanzarDia(any(), any())).thenReturn(Map.of("ok", true));
        var r = controller("http://localhost:8081", "sim", "dev").avanzarDia(FECHA, null);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(service).avanzarDia(FECHA, LocalDate.now(Constants.ZONA_CR));
    }

    @Test
    @DisplayName("hoyDatos explícito se respeta (corrida sin el guion de envejecer)")
    void hoyDatosExplicito() {
        controller("http://localhost:8081", "sim", "test").avanzarDia(FECHA, FECHA);
        verify(service).avanzarDia(FECHA, FECHA);
    }

    @Test
    @DisplayName("solo ADMIN, bajo /api/admin, y bean solo con sim + dev|test sin perfil productivo")
    void anotaciones() {
        assertThat(SimRelojController.class.getAnnotation(PreAuthorize.class).value()).isEqualTo("hasRole('ADMIN')");
        assertThat(SimRelojController.class.getAnnotation(RequestMapping.class).value()).containsExactly("/api/admin/sim");
        String expr = SimRelojController.class.getAnnotation(Profile.class).value()[0];
        assertThat(acepta(expr, "sim", "dev")).isTrue();
        assertThat(acepta(expr, "dev")).isFalse();
        assertThat(acepta(expr, "sim")).isFalse();
        assertThat(acepta(expr, "sim", "dev", "prod")).isFalse();
        assertThat(acepta(expr, "sim", "dev", "production")).isFalse();
        assertThat(acepta(expr, "sim", "dev", "staging")).isFalse();
        assertThat(acepta(expr, "default")).isFalse();
    }

    private static boolean acepta(String expr, String... perfiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles);
        return env.acceptsProfiles(Profiles.of(expr));
    }
}
