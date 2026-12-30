package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.consola.NegocioRapidoOnboardingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("NegocioRapidoOnboardingController")
class NegocioRapidoOnboardingControllerTest {

    private final NegocioRapidoOnboardingService servicio = mock(NegocioRapidoOnboardingService.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private final NegocioRapidoOnboardingController controller = new NegocioRapidoOnboardingController(servicio, scope);

    @Test
    @DisplayName("Un negocio que no viene de enlace recibe 204 vacío, no 404")
    void sinEnlaceResponde204() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(servicio.vieneDeEnlace(7L)).thenReturn(false);

        ResponseEntity<ResponseDTO> r = controller.estado();

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(r.getBody()).isNull();
        verify(servicio, never()).estado(7L);
    }

    @Test
    @DisplayName("Un negocio que sí viene de enlace sigue recibiendo su estado con 200")
    void conEnlaceResponde200() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(8L);
        when(servicio.vieneDeEnlace(8L)).thenReturn(true);
        when(servicio.estado(8L)).thenReturn(Map.of("completo", false));

        ResponseEntity<ResponseDTO> r = controller.estado();

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).isNotNull();
    }
}
