package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.CrmClientesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Cliente rápido desde la caja: formato y longitud validados en el servidor, sin guardar entradas con marcado. */
@DisplayName("CrmController.crear: validación del cliente nuevo (POS)")
class CrmCrearClienteValidacionTest {

    private CrmController controller;
    private CrmClientesService service;

    @BeforeEach
    void setUp() {
        controller = new CrmController();
        service = mock(CrmClientesService.class);
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentUserId()).thenReturn(1L);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(24L);
        com.hotclick.security.RateLimiter limiter = mock(com.hotclick.security.RateLimiter.class);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "crmClientesService", service);
        ReflectionTestUtils.setField(controller, "rateLimiter", limiter);
        when(limiter.tryAcquireEstricto(any(), org.mockito.ArgumentMatchers.anyInt(),
            org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
    }

    private Map<String, String> cuerpo(String nombre, String tel, String correo) {
        Map<String, String> b = new HashMap<>();
        b.put("nombre", nombre);
        b.put("telefono", tel);
        b.put("correo", correo);
        return b;
    }

    @Test
    @DisplayName("nombre con marcado, teléfono o correo inválidos → 400 con código y no se crea nada")
    void invalidosDan400() {
        String[][] casos = {
            {"<script>alert(1)</script>", null, null, "POS_CLIENTE_INVALIDO"},
            {"a".repeat(101), null, null, "POS_CLIENTE_INVALIDO"},
            {"Ana", "abc", null, "POS_CLIENTE_TELEFONO_INVALIDO"},
            {"Ana", null, "no-es-correo", "POS_CLIENTE_CORREO_INVALIDO"},
        };
        for (String[] c : casos) {
            ResponseEntity<?> r = controller.crear(cuerpo(c[0], c[1], c[2]));
            assertThat(r.getStatusCode().value()).isEqualTo(400);
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) ((ResponseDTO) r.getBody()).getData();
            assertThat(data).containsEntry("codigo", c[3]);
        }
        verify(service, never()).crear(any(), any(), any(), any());
    }

    @Test
    @DisplayName("datos normales se aceptan")
    void validosPasan() {
        when(service.crear(any(), any(), any(), any())).thenReturn(Map.of("id", 5));
        ResponseEntity<?> r = controller.crear(cuerpo("María Pérez", "8888-1234", "maria@correo.cr"));
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(service).crear("María Pérez", "8888-1234", "maria@correo.cr", 24L);
    }
}
